package app.marumaru

import app.marumaru.features.CustomFeeds
import app.marumaru.features.CustomSource
import app.marumaru.features.Feeds
import app.marumaru.features.Sources
import app.marumaru.networks.private.PrivateNet
import app.marumaru.networks.private.NetManifest
import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.net.HttpError
import app.marumaru.net.Page
import app.marumaru.ui.state.FeedRefresh
import app.marumaru.ui.state.FeedState
import app.marumaru.ui.state.pagingOperation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.net.job
import app.marumaru.ui.state.FeedUpdates
import app.marumaru.ui.state.HostTimings
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedUpdatesTest {
    private var now = 1_000_000L
    private val timings = HostTimings(clock = { now })
    private val updates = FeedUpdates()

    // Identical labels deliberately hide the server and account. Selecting jobs must never load them.
    private fun source(host: String?, operation: String = "public", key: String = "$operation:$host") =
        job("Mastodon", host, operation, key) { error("Unexpected network request") }

    private fun post(id: String, time: Long = 100) =
        Post(id, Network.Mastodon, "A", "@a", null, Instant.fromEpochMilliseconds(time), id)

    @Test fun privateFeedsUseTheApiAuthorityAndShareLimitsAcrossOperationsOnlyOnThatPort() {
        fun reader(host: String, api: String): Account {
            PrivateNet.remember(host, NetManifest(name = "Friends", api = api))
            return Account(Network.Private, host, "@lee", "fixture")
        }
        val first = reader("api.invalid:8443", "https://API.invalid:8443/posts/v1")
        val second = reader("api.invalid:9443", "https://api.invalid:9443/posts/v1")
        val third = reader("three.invalid:443", "/posts/v1")
        val other = first.copy(handle = "@ari")
        val accounts = listOf(first, second, third, other)
        val sources = Sources.following(accounts) {}
        assertEquals(listOf("api.invalid:8443", "api.invalid:9443", "three.invalid", "api.invalid:8443"), sources.map { it.host })
        assertEquals(4, sources.map { it.key }.distinct().size)
        val tab = Feeds.available(first) {}.single()
        val pinned = requireNotNull(Feeds.pinned(tab, accounts) {})
        assertEquals(sources.first().host, pinned.host)
        assertTrue(sources.none { it.key == pinned.key })
        assertFalse(pinned.key.contains("fixture"))
        assertFalse(pinned.key == Feeds.pinned(tab, listOf(first)) {}?.key)
        assertNull(Feeds.pinned(tab, listOf(other)) {})
        timings.failure(requireNotNull(pinned.host), pinned.operation, "default", 50, HttpError(429, "", "", "120"))
        assertEquals(setOf("three.invalid", "api.invalid:9443"), updates.next(sources, timings, now).map { it.host }.toSet())
        now += 120_001L
        assertTrue(timings.eligible("api.invalid:8443"))
    }

    @Test fun unidentifiablePrivateEndpointsCannotSupplySchedulingKeys() {
        val accounts = listOf("http://example.invalid", "https://name@host.invalid/api", "https://api.invalid:65536/v1", "https://other.invalid/api").mapIndexed { i, api ->
            val host = "invalid-api-$i.invalid"
            PrivateNet.remember(host, NetManifest(name = "Friends", api = api))
            Account(Network.Private, host, "@lee", "fixture")
        }
        assertTrue(Sources.following(accounts) {}.all { it.host == null })
        assertTrue(updates.next(Sources.following(accounts) {}, timings, now).isEmpty())
    }

    @Test fun dispatchCanPromoteTheNinthHostWithoutReorderingSourcesOrSharingCursors() {
        val jobs = (1..9).map { source("host$it.example") } + source("host9.example", key = "second-reader")
        for (n in 1..9) timings.record("host$n.example", 1000L, 1, operation = "public")
        timings.record("host9.example", 10L, 6, operation = "public")
        timings.record("host4.example", 10L, 6, operation = pagingOperation("public"))
        assertEquals(jobs.takeLast(2), timings.dispatch(jobs).take(2))
        assertEquals("host4.example", timings.dispatch(jobs, older = true).first().host)
        assertEquals("host1.example", jobs.first().host)
        assertEquals(jobs.size, timings.dispatch(jobs).map { it.key }.distinct().size)
        repeat(3) {
            timings.record("host9.example", 2000L, 0, operation = "public")
            timings.record("host1.example", 40L, 5, operation = "public")
        }
        assertEquals("host1.example", timings.dispatch(jobs).first().host)
    }

    @Test fun aPartialPrivatePageKeepsUsableRowsAndDefersBothManualAndAutomaticReads() = runBlocking {
        val a = Account(Network.Private, "api.invalid:9443", "@lee", "first")
        val b = a.copy(handle = "@ari", token = "second")
        PrivateNet.remember(a.host, NetManifest(name = "Friends", api = "https://api.invalid:9443/v1"))
        val feed = Feeds.available(a) {}.single()
        val readers = listOf(a, b)
        val host = requireNotNull(Feeds.pinned(feed, readers) {}?.host)
        val page = Feeds.fetchAll(feed, readers, {}, null) { _, reader, _ ->
            if (reader == a) throw HttpError(429, "", "", "120")
            Page(listOf(post("first")), "next")
        }
        assertEquals("first", page.posts.single().id)
        assertEquals(120_000L, page.retryAfterMs)
        timings.limit(host, page.retryAfterMs)
        assertFalse(timings.eligible(host))
        assertTrue(runCatching { timings.readPage(host) { error("limited port") } }.exceptionOrNull() is HttpError)
        assertTrue(timings.readPage("api.invalid:8443") { true })
        now += 120_001
        assertTrue(timings.readPage(host) { true })
    }

    @Test fun singleHostKeywordLimitsKeepRowsAndEachWordsPosition() = runBlocking {
        val source = CustomSource(CustomSource.Kind.Keyword, "one,two,three")
        val token = "next\twith\nlines"
        val page = CustomFeeds.eachWord(source, null) { word, _ ->
            when (word.value) {
                "one" -> Page(listOf(post("visible")), token)
                "two" -> throw HttpError(429, "", "Busy", "300")
                else -> throw HttpError(429, "", "Busy", "120")
            }
        }
        assertEquals(listOf("visible"), page.posts.map { it.id })
        assertEquals(300_000L, page.retryAfterMs)
        timings.limit("one.example", page.retryAfterMs)
        now += 299_999
        assertFalse(timings.eligible("one.example:443"))
        assertTrue(timings.eligible("one.example:8443"))
        assertTrue(timings.eligible("two.example"))
        now++
        val next = timings.readPage("one.example") {
            CustomFeeds.eachWord(source, requireNotNull(page.next)) { word, cursor ->
                if (word.value == "one") {
                    assertEquals(token, cursor)
                    throw HttpError(429, "", "Busy")
                }
                assertNull(cursor)
                Page(listOf(post(word.value)), null)
            }
        }
        assertEquals(listOf("two", "three"), next.posts.map { it.id })
        assertEquals(60_000L, next.retryAfterMs)
        val last = CustomFeeds.eachWord(source, requireNotNull(next.next)) { word, cursor ->
            assertEquals("one", word.value)
            assertEquals(token, cursor)
            Page(listOf(post("last")), null)
        }
        assertEquals("last", last.posts.single().id)
        assertNull(last.next)
        assertEquals(0L, last.retryAfterMs)
    }

    @Test fun allFailedTagsKeepTheLongestRetryOnInitialAndOlderPages() = runBlocking {
        val source = CustomSource(CustomSource.Kind.Tag, "one,two")
        val first = CustomFeeds.eachWord(source, null) { word, _ -> Page(emptyList(), word.value) }
        for (cursor in listOf(null, requireNotNull(first.next))) {
            val error = runCatching {
                CustomFeeds.eachWord(source, cursor) { word, _ ->
                    if (word.value == "one") throw HttpError(500, "", "Unavailable")
                    throw HttpError(429, "", "Busy", "300")
                }
            }.exceptionOrNull()
            assertEquals("300", (error as? HttpError)?.retryAfter)
        }
    }

    @Test fun newerAndOlderPositionsStayWithTheServingAccount() {
        val accounts = listOf("a", "b").map { Account(Network.Mastodon, "same.example", "@$it", "test") }
        val (a, b) = Sources.following(accounts) {}
        val run = FeedRefresh(1)
        val left = run.sourceDone(FeedState(version = 1), a.key, "81", "100")
        assertTrue(run.answered(a.key))
        assertFalse(run.answered(b.key))
        val both = run.sourceDone(left, b.key, "281", "300")
        assertEquals("100", updates.since(a, both))
        assertEquals("300", updates.since(b, both))
        updates.advance(a, Page(emptyList(), "99", "101"))
        updates.advance(a, Page(emptyList(), null))
        assertEquals("101", updates.since(a, both))
        assertEquals("300", updates.since(b, both))
        assertEquals(mapOf(a.key to "81", b.key to "281"), both.next)
        assertNull(FeedUpdates().since(a, FeedState()))
        assertNull(updates.since(source("same.example", key = a.key), both))
    }

    @Test fun pollingChecksOnlyPublicPreviewsAndRetainsSkippedRowsForTheNextRead() = runBlocking {
        val reader = Account(Network.Mastodon, "social.example", "@a", "test")
        val a = Sources.following(listOf(reader)) {}.single()
        val feed = FeedState(newest = mapOf(a.key to "100"))
        val media = Media("https://media.example/full.jpg", "https://media.example/small.jpg", null)
        val ready = post("preview").copy(picturesPending = true, media = listOf(media))
        val original = ready.copy(id = "original", media = listOf(media.copy(thumb = null)))
        val privatePost = ready.copy(id = "private", network = Network.Private)
        val hidden = listOf(original, privatePost, ready.copy(id = "quote", quoted = original),
            ready.copy(id = "mixed", media = ready.media + original.media),
            ready.copy(id = "protected", media = listOf(media.copy(thumb = "https://private.example/photo"))))
        val checks = mutableListOf<String>()
        suspend fun read(posts: List<Post>) {
            updates.checkPreviews(a, Page(posts, null, "110"), posts, { true }) { post, index ->
                checks += "${post.id}-$index"
            }
        }
        try {
            PrivateNet.useAccounts(listOf(Account(Network.Private, "private.example", "@a", "test")))
            read(hidden + ready)
            assertEquals(listOf("preview-0"), checks)
            assertEquals("100", updates.since(a, feed))
            checks.clear()
            read(List(4) { ready.copy(id = "p$it") })
            assertEquals(listOf("p0-0", "p1-1", "p2-2"), checks)
            assertEquals("100", updates.since(a, feed))
            read(listOf(ready))
            assertEquals("110", updates.since(a, feed))
        } finally {
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun doNotAdvanceAnInvalidOrFullBufferPastUnstagedRows() {
        val a = Sources.following(listOf(Account(Network.Misskey, "notes.example", "@a", "test"))) {}.single()
        val feed = FeedState(newest = mapOf(a.key to "note"))
        val expired = FeedUpdates { false }
        expired.advance(a, Page(emptyList(), null, "unread"))
        assertEquals("note", expired.since(a, feed))
        updates.offer(List(FeedUpdates.LIMIT) { post("p$it") }, emptyList(), emptySet(), false)
        updates.advance(a, Page(emptyList(), null, "unread"))
        assertEquals("note", updates.since(a, feed))
    }

    @Test fun oneHostStillWorkingLeavesOneSlotForOtherServers() {
        val sources = listOf(source("one.example:443"), source("two.example"), source("three.example"))
        val next = updates.next(sources, timings, now, setOf("one.example"))
        assertEquals(listOf(sources[1]), next)
        assertTrue(updates.next(sources, timings, now, setOf("one.example", "two.example")).isEmpty())
    }

    @Test fun aFastOlderPageDoesNotWinTheNextCheckForNewPosts() {
        val accounts = listOf("old.example", "busy.example", "steady.example").map {
            Account(Network.Mastodon, it, "@reader", "fixture")
        }
        val sources = Sources.following(accounts) {}
        timings.record("old.example", 15, 0, operation = "following", returned = 8)
        timings.record("busy.example", 200, 3, operation = "following")
        timings.record("steady.example", 250, 2, operation = "following")
        timings.record("old.example", 20, 8, operation = pagingOperation("following"))
        assertEquals(listOf("busy.example", "steady.example"), updates.next(sources, timings, now).map { it.host })
    }

    @Test fun aRateLimitWhileWaitingForASlotPreventsDispatch() = runBlocking {
        val selected = updates.next(listOf(source("one.example")), timings, now).single()
        val slots = Semaphore(1, acquiredPermits = 1)
        val queued = async(start = CoroutineStart.UNDISPATCHED) {
            updates.readIfEligible(selected, timings, slots, { true }) { error("Host entered cooldown while queued") }
        }
        timings.failure("One.example:443", pagingOperation("following"), "default", 120, HttpError(429, "", "", "120"))
        slots.release()
        assertNull(queued.await())
        assertEquals(1, slots.availablePermits)
    }

    @Test fun fastOldAndFilteredPagesCannotOutrankHostSupplyingANewRow() {
        val timings = HostTimings(clock = { 10L })
        val current = listOf(post("top", 80))
        fun read(host: String, ms: Long, vararg rows: Post) {
            val sample = timings.UpdateRead()
            sample.received(ms, rows.size)
            val count = updates.offer(rows.toList(), current, emptySet(), ranked = false) { batch ->
                batch.filterNot { it.id == "blocked" }
            }
            sample.complete(host, "following", count)
        }
        read("one.example", 5, post("old", 70), post("blocked", 90))
        read("two.example", 200, post("fresh", 85))
        read("one.example", 5, post("fresh", 85))
        assertEquals(HostTimings.Outcome.NoMatches, timings.lastAttempt("one.example", "following")?.outcome)
        assertEquals(5L, timings.estimate("one.example", "following"))
        assertEquals(listOf("two.example", "one.example"), timings.order(listOf("one.example", "two.example"), "following"))
    }

    @Test fun chronologicalBatchRequiresStrictlyNewCheckedUnseenPosts() {
        val current = listOf(post("older", 30), post("newest", 70), post("last", 20))
        val fresh = post("fresh")
        val checking = post("checking", 110).copy(picturesPending = true)
        updates.offer(
            listOf(post("newest"), post("stale", 69), post("tie", 70), post("read"), checking, fresh, fresh),
            current, setOf("read"), ranked = false,
        )
        assertEquals(listOf(fresh), updates.pending)
        val checked = checking.copy(picturesPending = false)
        updates.offer(listOf(fresh, checked), current, emptySet(), ranked = false)
        assertEquals(listOf(checked, fresh), updates.pending)
        // Another source published one row in the meantime. The reader saw the other elsewhere.
        updates.offer(emptyList(), current + checked, setOf(fresh.id), ranked = false)
        assertTrue(updates.pending.isEmpty())
    }

    @Test fun latestKeepsTheNewestVisibleRowsRegardlessOfWhichServerFinishesFirst() {
        val fast = List(FeedUpdates.LIMIT) { post("fast-$it", 100L - it) }
        val newest = post("newest", 110)
        val slow = listOf(post("hidden", 120), newest, fast.first())
        for (pages in listOf(listOf(fast, slow), listOf(slow, fast))) {
            val buffer = FeedUpdates()
            pages.forEach { page ->
                buffer.offer(page, emptyList(), emptySet(), ranked = false) { rows -> rows.filterNot { it.id == "hidden" } }
            }
            assertEquals(listOf(newest) + fast.dropLast(1), buffer.pending)
        }
    }

    @Test fun matchingTimesAndScoresUseTheSameOrderAcrossHostsOnBothSorts() {
        val a = post("a").copy(host = "a.example", appreciations = 4)
        val b = post("b").copy(host = "b.example", appreciations = 4)
        for (sort in Sort.entries) for (pages in listOf(listOf(a, b), listOf(b, a))) {
            val buffer = FeedUpdates()
            pages.forEach { buffer.offer(listOf(it), emptyList(), emptySet(), ranked = false, sort = sort) }
            assertEquals(listOf(a, b), buffer.pending)
        }
    }

    @Test fun aLaterHighScoreCanDisplaceTheLowestScoreInAFullTopBatch() {
        val fast = List(FeedUpdates.LIMIT) { post("fast-$it", 100L + it).copy(appreciations = 20 - it) }
        val best = post("best", 90).copy(appreciations = 30)
        updates.offer(fast, emptyList(), emptySet(), ranked = false, sort = Sort.Top)
        val added = updates.offer(listOf(best, post("newer", 150)), emptyList(), emptySet(), ranked = false, sort = Sort.Top)
        assertEquals(1, added)
        assertEquals(listOf(best) + fast.dropLast(1), updates.pending)
    }

    @Test fun rankedBatchKeepsTheSuppliedOrderAndExcludesPrivatePostsEvenWithAnEmptyFeed() {
        val older = post("interesting", 10)
        val newer = post("new", 90)
        val privatePost = post("members").copy(network = Network.Private)
        updates.offer(listOf(privatePost), emptyList(), emptySet(), ranked = true)
        assertTrue(updates.pending.isEmpty())
        updates.offer(
            listOf(older, post("read"), privatePost, post("checking").copy(picturesPending = true), newer, older),
            listOf(post("current", 200)), setOf("read"), ranked = true,
        )
        assertEquals(listOf(older, newer), updates.pending)
    }

    @Test fun emptyTimelineAcceptsItsFirstPageAndStopsPollingAtTheBufferLimit() {
        val posts = (1..(FeedUpdates.LIMIT + 5)).map { post("post-$it") }
        val sources = listOf(source("one.example"))
        updates.offer(posts, emptyList(), emptySet(), ranked = false)
        assertEquals(posts.take(FeedUpdates.LIMIT), updates.pending)
        assertTrue(updates.next(sources, timings, now).isEmpty())
        updates.clear()
        assertTrue(updates.pending.isEmpty())
        assertEquals(sources, updates.next(sources, timings, now))
    }

    @Test fun firstSlotUsesActualServerAndOperationAndValuesFreshResults() {
        val stale = source("stale.example")
        val slow = source("slow.example")
        val fast = source("fast.example")
        timings.record("stale.example", 10, 0, operation = "public")
        timings.record("slow.example", 900, 3, operation = "public")
        timings.record("fast.example", 100, 3, operation = "public")
        timings.record("slow.example", 2, 8, operation = "following")
        val picks = updates.next(listOf(stale, slow, fast), timings, now)
        assertEquals(2, picks.size)
        assertEquals(fast, picks.first())
    }

    @Test fun aFastPublicReadCanLeadASlowFollowingReadAndTheOrderCanChange() {
        val following = source("home.example", "following")
        val publicFeed = source("public.example")
        val sources = listOf(following, publicFeed)
        timings.record("home.example", 800, 2, operation = "following")
        timings.record("public.example", 50, 2, operation = "public")
        assertEquals(publicFeed, updates.next(sources, timings, now).first())
        now += 60_000
        timings.record("home.example", 50, 2, operation = "following")
        timings.record("public.example", 800, 2, operation = "public")
        assertEquals(following, updates.next(sources, timings, now).first())
    }

    @Test fun uncachedHostsCanBeSampledWithoutAttributingMultiHostSourcesToOneServer() {
        val uncached = source("new.example")
        val known = source("known.example")
        timings.record("known.example", 40, 3, operation = "public")
        assertNull(timings.estimate("new.example", "public"))
        val picks = updates.next(listOf(source(null), uncached, known), timings, now)
        assertEquals(listOf(known, uncached), picks)
        assertNull(timings.estimate("new.example", "public"))
    }

    @Test fun cooldownAppliesToTheWholeServerAcrossAccountsAndOperationsButNotOtherPorts() {
        val one = source("Social.example.", "following", "account:one")
        val two = source("social.example", "following", "account:two")
        val publicFeed = source("SOCIAL.example:443")
        val alternate = source("social.example:8443")
        val timelines = listOf(one, two, publicFeed)
        val first = updates.next(timelines, timings, now).single()
        now += 44_999
        assertEquals(listOf(alternate), updates.next(timelines + alternate, timings, now))
        now++
        val second = updates.next(timelines + alternate, timings, now).single()
        now += 45_000
        val third = updates.next(timelines, timings, now).single()
        assertEquals(timelines.toSet(), setOf(first, second, third))
    }

    @Test fun retryAfterBlocksSpeculativeReadsOnThatHostUntilItExpires() {
        val blocked = source("busy.example", "following")
        val other = source("other.example")
        timings.record("busy.example", 200, 0, failed = true, retryAfterMs = 120_000, operation = "public")
        val sources = listOf(blocked, other)
        assertEquals(listOf(other), updates.next(sources, timings, now))
        now += 119_999
        assertTrue(updates.next(listOf(blocked), timings, now).isEmpty())
        now++
        assertEquals(listOf(blocked), updates.next(listOf(blocked), timings, now))
    }

    @Test fun rotatingSlotEventuallyIncludesEvenTheSlowestOfFiveServers() {
        val sources = (1..5).map { i ->
            val host = "host$i.example"
            timings.record(host, 100L * i, 2, operation = "public")
            source(host)
        }
        val sampled = mutableSetOf<String>()
        repeat(sources.size * 2) {
            val picks = updates.next(sources, timings, now)
            assertEquals(2, picks.size)
            assertEquals(2, picks.map { it.host }.toSet().size)
            picks.mapTo(sampled) { it.key }
            now += 60_000
        }
        assertEquals(sources.map { it.key }.toSet(), sampled)
    }

    @Test fun quietServerBacksOffWhileItsSiblingKeepsDelivering() {
        val busy = source("one.example")
        val quiet = source("two.example")
        val both = listOf(busy, quiet)
        assertEquals(both, updates.next(both, timings, now))
        updates.completed(quiet, timings, false)
        updates.completed(busy, timings, true)
        assertEquals(45_000L, updates.delayUntilNext(both, timings, now))
        now += 45_000
        assertEquals(listOf(busy), updates.next(both, timings, now))
        updates.completed(busy, timings, true)
        now += 15_000
        assertEquals(listOf(quiet), updates.next(both, timings, now))
        updates.completed(quiet, timings, false)
        assertEquals(120_000L, updates.delayUntilNext(listOf(quiet), timings, now))
        assertEquals(30_000L, updates.delayUntilNext(both, timings, now))
        now += 30_000
        assertEquals(listOf(busy), updates.next(both, timings, now))
    }

    @Test fun cooldownCoversAliasesButNotOtherPortsAndRecoveryResetsOnlyThatHost() {
        val source = source("one.example")
        val alias = source("ONE.example.:443")
        val alternate = source("one.example:8443")
        for (delay in listOf(60_000L, 120_000L, 240_000L, 240_000L)) {
            assertEquals(listOf(source), updates.next(listOf(source), timings, now))
            updates.completed(source, timings, false)
            assertEquals(delay, updates.delayUntilNext(listOf(alias), timings, now))
            assertEquals(listOf(alternate), updates.next(listOf(alias, alternate), timings, now))
            now += delay
        }
        assertEquals(listOf(alias), updates.next(listOf(alias), timings, now))
        updates.completed(alias, timings, true)
        assertEquals(45_000L, updates.delayUntilNext(listOf(source), timings, now))
    }
}

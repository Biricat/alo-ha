package app.marumaru

import app.marumaru.ai.Classify
import app.marumaru.features.hideOnAccount
import app.marumaru.features.target
import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Layout
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.ui.screens.TailOrder
import kotlin.time.Duration.Companion.seconds
import app.marumaru.model.filtered
import app.marumaru.ui.screens.feedRows
import app.marumaru.ui.state.interactionKey
import app.marumaru.ui.state.FeedRefresh
import app.marumaru.ui.state.FeedRefresh.RecommendationNotice
import app.marumaru.ui.state.FeedState
import app.marumaru.ui.state.appendPage
import app.marumaru.ui.state.applyPictureResult
import app.marumaru.ui.state.ownPictures
import app.marumaru.ui.state.preparePictures
import app.marumaru.ui.state.finishPictureCheck
import app.marumaru.ui.state.withLike
import org.junit.Assert.*
import org.junit.Test

class FeedRefreshTest {
    private fun post(id: String) = Post(id, Network.Mastodon, "Lee", "@lee", null, Epoch, "Text")
    private val first = post("a")
    private val other = post("b")
    private val start = FeedState(loading = true, version = 12)

    @Test fun coldFeedsSettleOnlyBeyondTheFurthestVisiblePostInEitherArrivalOrder() {
        val a = post("a").copy(createdAt = Epoch + 1.seconds, appreciations = 4)
        val b = post("b").copy(createdAt = Epoch + 2.seconds, appreciations = 1)
        val c = b.copy(id = "c")
        for (sort in Sort.entries) for (reversed in listOf(false, true)) for (seen in listOf(false, true)) {
            val run = FeedRefresh(12)
            val pages = listOf(listOf(a), listOf(c, b)).let { if (reversed) it.reversed() else it }
            val prefix = if (seen) listOf(post("one"), post("two")) else emptyList()
            var state = run.arrive(start, prefix + pages.first(), setOf(pages.first().first().id), 1)
            state = run.sourceDone(state, "first", "p1")
            prefix.reversed().forEach { run.exposed(it.id) }
            state = run.arrive(state, pages.last(), emptySet(), 2)
            state = run.sourceDone(state, "second", "p2")
            val done = run.finish(state, 3, sort)
            val expected = prefix + if (sort == Sort.Latest) listOf(b, c, a) else listOf(a, b, c)
            assertEquals(expected, done.posts)
            assertEquals(state.next, done.next)
            val rendered = state.posts.map { it.id }.toMutableList()
            TailOrder().apply(rendered, done.settledTail)
            assertEquals(expected.map { it.id }, rendered)
        }
    }

    @Test fun settlingDoesNotMoveDelayedPicturesOrReapplyAfterReveal() {
        val order = mutableListOf("first", "b", "photo", "c", "a")
        val settled = TailOrder()
        val tail = listOf("a", "b", "c")
        settled.apply(order, tail)
        assertEquals(listOf("first", "b", "photo", "a", "c"), order)
        order.add(0, "new")
        order.remove("photo")
        settled.apply(order, tail)
        assertEquals(listOf("new", "first", "b", "a", "c"), order)
    }

    @Test fun firstHostsSplitPageStaysTogetherAboveCachedPosts() {
        val cached = List(40) { post("old$it") }
        val fresh = List(20) { post("new$it") }
        val run = FeedRefresh(12, cached)
        var state = run.arrive(start.copy(posts = cached), fresh.take(12), setOf("new0"), 10, "one")
        assertEquals(fresh.take(12) + cached, state.posts)
        state = run.arrive(state, listOf(other), setOf("b"), 20, "two")
        state = run.arrive(state, fresh.drop(12) + cached.first(), emptySet(), 30, "one")
        assertEquals(fresh + cached + other, state.posts)
        assertEquals(fresh.map { it.id }.toSet(), state.leadIds)
        // After the first overlap the rest of the old page must stay below the cache.
        val older = post("extra")
        assertEquals(state.posts + older, run.arrive(state, listOf(older), emptySet(), 40, "one").posts)
    }

    @Test fun rankedAndDelayedRowsKeepTheirExistingAppendOrder() {
        val cached = start.copy(posts = listOf(first))
        for (ranked in listOf(false, true)) {
            val run = FeedRefresh(12, cached.posts, keepIfEmpty = ranked)
            val lead = run.arrive(cached, listOf(other), setOf("b"), 1, "one")
            val late = post("late")
            val result = run.arrive(lead, listOf(late), emptySet(), 2, if (ranked) "one" else null)
            assertEquals(listOf(other, first, late), result.posts)
        }
    }

    @Test fun anotherHostCanFinishDuringTheFirstPictureCheck() {
        for (reverse in listOf(false, true)) {
            val run = FeedRefresh(12)
            val pending = first.copy(picturesPending = true)
            var state = run.arrive(start, listOf(pending), emptySet(), 1)
            assertTrue(state.loading)
            state = run.sourceDone(state, "a.example", "a2")
            fun check() {
                state = run.checked(state.copy(posts = state.posts.map { if (it.id == first.id) first else it }), setOf("a"), 80)
            }
            if (reverse) check()
            state = run.arrive(state, listOf(other), setOf("b"), 100)
            state = run.sourceDone(state, "b.example", "b2")
            if (!reverse) check()
            assertFalse(state.loading)
            assertEquals(if (reverse) listOf(first, other) else listOf(other, first), state.posts)
            assertEquals(mapOf("a.example" to "a2", "b.example" to "b2"), state.next)
            val changed = state.copy(posts = state.posts.map { it.copy(liked = true) }, next = state.next + ("b.example" to "b3"))
            state = run.finish(run.arrive(changed, listOf(other), setOf("b"), 150), 200)
            assertEquals(changed.posts, state.posts)
            assertEquals("b3", state.next["b.example"])
        }
    }

    @Test fun emptyAndFilteredResponsesCannotWin() {
        val run = FeedRefresh(12)
        val empty = run.sourceDone(start, "no matches", "older")
        val filtered = run.arrive(empty, listOf(first), emptySet(), 10)
        assertTrue(filtered.loading)
        assertTrue(run.checked(filtered, setOf("old"), 30).loading)
        val fresh = run.arrive(filtered, listOf(other), setOf("b"), 80)
        assertFalse(fresh.loading)
        assertEquals(80L, fresh.updatedAt)
        assertEquals(listOf(other, first), fresh.posts)
        assertEquals("older", fresh.next["no matches"])
    }

    @Test fun staleGenerationCannotWriteRowsOrCursors() {
        val run = FeedRefresh(11)
        assertSame(start, run.arrive(start, listOf(first), setOf("a"), 10))
        assertSame(start, run.sourceDone(start, "a", "cursor"))
        assertSame(start, run.checked(start, setOf("a"), 50))
        assertSame(start, run.finish(start, 100))
    }

    @Test fun offlineKeepsPreviousSnapshotButAuthoritativeEmptyClearsIt() {
        val cached = start.copy(posts = listOf(other), updatedAt = 4)
        val run = FeedRefresh(12, cached.posts)
        val offline = run.finish(cached.copy(errors = listOf("offline")), 50)
        assertEquals(cached.posts, offline.posts)
        assertEquals(4L, offline.updatedAt)
        val empty = run.finish(run.sourceDone(cached, "host", null), 50)
        assertTrue(empty.posts.isEmpty())
        assertFalse(empty.loading)
        assertEquals(50L, empty.updatedAt)
    }

    @Test fun repeatedRowsDoNotBeatAnotherHostsFirstNewResult() {
        val cached = start.copy(posts = listOf(first.copy(liked = true)))
        val run = FeedRefresh(12, cached.posts)
        val repeat = run.arrive(cached, listOf(first), setOf("a"), 10)
        assertTrue(repeat.loading)
        assertEquals(cached.posts, repeat.posts)
        assertTrue(run.checked(repeat, setOf("a"), 40).loading)
        val fresh = run.arrive(repeat, listOf(other), setOf("b"), 80)
        assertEquals(listOf(other) + cached.posts, fresh.posts)
        assertFalse(fresh.loading)
    }

    @Test fun emptyRecommendationsKeepTheCurrentListReadable() {
        val cached = start.copy(posts = listOf(first))
        val run = FeedRefresh(12, cached.posts, keepIfEmpty = true)
        val done = run.finish(run.sourceDone(cached, "server", null), 100)
        assertEquals(cached.posts, done.posts)
        assertFalse(done.loading)
        assertEquals(RecommendationNotice.CaughtUp, run.recommendationNotice(done, visible = true, unread = 0))
    }

    @Test fun aFastNewRecommendationAlreadyReadBeforeTheLastHostRepliesIsStillProgress() {
        for (photo in listOf(false, true)) {
            val run = FeedRefresh(12, listOf(first), keepIfEmpty = true)
            var state = run.arrive(start.copy(posts = listOf(first)), listOf(other.copy(picturesPending = photo)),
                if (photo) emptySet() else setOf(other.id), 10)
            state = run.sourceDone(state, "fast", null)
            if (photo) state = run.checked(state.copy(posts = listOf(other, first)), setOf(other.id), 20)
            assertFalse(state.loading)
            val done = run.finish(run.sourceDone(state, "slow", null), 500)
            assertNull(run.recommendationNotice(done, visible = true, unread = 0))
        }
    }

    @Test fun repeatedFirstPagesOnlyEstablishExhaustionWhenNoOlderCursorRemains() {
        val cached = start.copy(posts = listOf(first))
        val run = FeedRefresh(12, cached.posts, keepIfEmpty = true)
        val repeat = run.arrive(cached, listOf(first), setOf(first.id), 10)
        val fast = run.sourceDone(repeat, "fast", "older")
        val done = run.finish(run.sourceDone(fast, "slow", null), 100)
        assertEquals(cached.posts, done.posts)
        assertEquals(RecommendationNotice.NoNewSuggestions, run.recommendationNotice(done, true, 0))
        assertNull(run.recommendationNotice(done, visible = false, unread = 0))
        assertNull(run.recommendationNotice(done, visible = true, unread = 1))
        assertNull(run.recommendationNotice(done.copy(loadingMore = true), true, 0))
        assertNull(run.recommendationNotice(done.copy(pageFailures = mapOf("fast" to "offline")), true, 0))
        assertNull(run.recommendationNotice(done.copy(errors = listOf("offline")), true, 0))
        assertNull(run.recommendationNotice(done.copy(version = 13), true, 0))
        assertNull(run.recommendationNotice(done.copy(posts = listOf(first.copy(picturesPending = true))), true, 0))
        val last = done.appendPage("fast", "older", listOf(first), "older")
        assertEquals(RecommendationNotice.CaughtUp, run.recommendationNotice(last, true, 0))
    }

    @Test fun attachmentsUseTheirOwnTrustAndReaderEvenInAnAlreadyCheckedRow() {
        val photo = Media("photo", null, 1f)
        val quote = other.copy(handle = "@guest", via = "reader", media = listOf(photo))
        val wrapper = first.copy(quoted = quote)
        val rules = FilterSpec(trustedPeople = setOf("Mastodon:lee"))
        val seen = mutableListOf<Post>()
        fun prepare(p: Post) = p.preparePictures(rules, true) {
            seen += it
            if (it.via == "reader" && it.media == listOf(photo)) Classify.Saved(nudity = true) else null
        }
        assertSame(wrapper, prepare(wrapper))
        val trusted = first.copy(media = listOf(photo))
        assertSame(trusted, prepare(trusted))
        assertSame(quote, quote.preparePictures(rules, false) { error("Checks disabled") })
        val checked = prepare(quote)
        assertTrue(checked.covered && checked.nudity)
        assertFalse(checked.picturesPending)
        val switched = quote.copy(via = "other")
        val edited = quote.copy(media = listOf(Media("edited", null, 1f)))
        assertTrue(prepare(switched).picturesPending)
        assertTrue(prepare(edited).picturesPending)
        assertEquals(listOf(quote, switched, edited), seen)
        assertSame(quote, quote.ownPictures())
        val outer = wrapper.copy(media = listOf(photo))
        assertEquals(trusted, outer.ownPictures())
        assertSame(quote, outer.copy(picturesPending = true).finishPictureCheck(trusted, false).quoted)
    }

    @Test fun timeoutReleasesOnlyTextUntilARealVerdictArrives() {
        val waiting = first.copy(picturesPending = true)
        for (showSensitive in listOf(false, true)) {
            val fallback = waiting.finishPictureCheck(null, showSensitive)
            assertFalse(fallback.picturesPending)
            assertTrue(fallback.unchecked)
            assertTrue(fallback.covered)
            val visible = waiting.applyPictureResult(fallback)
            val safe = fallback.finishPictureCheck(first, showSensitive)
            assertEquals(first, visible.applyPictureResult(safe))
            val sensitive = fallback.finishPictureCheck(first.copy(nudity = true), showSensitive)
            assertTrue(sensitive.nudity)
            assertFalse(sensitive.unchecked)
            assertEquals(!showSensitive, sensitive.covered)
        }
    }

    @Test fun cachedVerdictIsAppliedEvenWithoutTextLabels() {
        val checked = first.preparePictures(Classify.Saved(imageLabels = listOf("shore"), nudity = true, named = false), false)
        assertTrue(checked.nudity && checked.covered)
        assertFalse(checked.picturesPending)
        assertEquals(listOf("shore"), checked.imageLabels)
        assertTrue(first.preparePictures(null, true).picturesPending)
    }

    @Test fun aLatePictureResultCannotUndoAnEditOrApplyToAnotherPhoto() {
        val old = first.copy(media = listOf(Media("old", null, 1f)), via = "one")
        val pending = old.copy(text = "New text", liked = true, visibility = "private", picturesPending = true)
        val done = old.copy(nudity = true, covered = true)
        assertEquals(pending.copy(picturesPending = false, nudity = true, covered = true), pending.applyPictureResult(done))
        for (newer in listOf(pending.copy(via = "two"), pending.copy(media = listOf(Media("new", null, 1f))))) {
            assertSame(newer, newer.applyPictureResult(done))
        }
    }

    @Test fun aLateDiskSnapshotIsStillReplacedByAnAuthoritativeEmptyResponse() {
        val run = FeedRefresh(12)
        run.restored(listOf(first))
        val disk = start.copy(posts = listOf(first))
        assertTrue(run.finish(run.sourceDone(disk, "a", null), 100).posts.isEmpty())
    }

    @Test fun mixedBatchPreservesChangesMadeDuringRefreshButAcceptsOtherServerEdits() {
        val old = listOf(first, other)
        val changed = first.copy(liked = true, covered = true, visibility = "private")
        val edited = other.copy(text = "Corrected")
        val state = start.copy(posts = listOf(changed, other))
        val result = FeedRefresh(12, old).arrive(state, listOf(post("c"), first, edited), setOf("c"), 20)
        assertEquals(listOf(post("c"), edited, changed), result.posts)
    }

    @Test fun emptyResponseDoesNotEraseRowsAddedDuringTheRead() {
        val run = FeedRefresh(12, listOf(first))
        val state = start.copy(posts = listOf(first, other))
        assertEquals(listOf(other), run.finish(run.sourceDone(state, "a", null), 100).posts)
    }

    @Test fun bothSecondPagesKeepTheLikePictureCheckAndNewBlock() {
        val photo = first.copy(host = "one.example", via = "reader", media = listOf(Media("photo", null, 1f)),
            unchecked = true, covered = true, appreciations = 3)
        val blocked = other.copy(host = "two.example", handle = "@hidden", via = "reader")
        val checked = photo.copy(covered = false, unchecked = false, imageLabels = listOf("shore"))
        val cursors = mapOf("one" to "a2", "two" to "b2")
        for (order in listOf(cursors.keys.toList(), cursors.keys.reversed())) {
            var s = FeedState(posts = listOf(photo, blocked), loadingMore = true, next = cursors)
            // The two requests have already started. A tap, a successful picture retry and
            // a confirmed block land before either server returns its overlapping page.
            val edits = mapOf(photo.interactionKey to photo.withLike(true))
            s = s.copy(posts = listOf(photo.applyPictureResult(checked), blocked))
            val filter = FilterSpec().hideOnAccount("reader", blocked.target())
            val expected = mutableListOf(checked.copy(liked = true, appreciations = 4))
            for (source in order) {
                val cursor = cursors.getValue(source)
                val fresh = post(cursor)
                val page = listOf(photo, blocked.copy(id = "hidden-$cursor"), fresh)
                s = s.appendPage(source, cursor, page, source + "3")
                expected += fresh
                val visible = s.posts.filtered(filter, keepOrder = true)
                assertEquals(expected, feedRows(visible, Layout.Timeline, emptySet(), edits))
            }
            assertEquals(mapOf("one" to "one3", "two" to "two3"), s.next)
        }
    }

    @Test fun bothSourceOrdersKeepBothPagesAndTheCheckedRowInAllAndForYou() {
        for (ranked in listOf(false, true)) for (checkFirst in listOf(false, true)) {
            val run = FeedRefresh(12, keepIfEmpty = ranked)
            var s = run.arrive(start, listOf(first.copy(picturesPending = true)), emptySet(), 1)
            s = run.sourceDone(s, "one", "a2")
            val checked = first.copy(covered = true, liked = true)
            fun completeCheck() {
                val ready = s.copy(posts = s.posts.map { if (it.id == first.id) checked else it })
                s = run.checked(ready, setOf(first.id), 5)
            }
            if (checkFirst) completeCheck()
            s = run.arrive(s, listOf(other), setOf(other.id), 10)
            s = run.sourceDone(s, "two", "b2")
            val anchor = s.posts.first()
            if (!checkFirst) completeCheck()
            for ((host, cursor) in listOf("two" to "b2", "one" to "a2")) {
                assertEquals(cursor, s.next[host])
                s = s.appendPage(host, cursor, listOf(first, post(cursor)), host + "3")
                assertSame(s, s.appendPage(host, cursor, listOf(post("late")), null))
            }
            s = run.finish(s, 100)
            assertSame(anchor, s.posts.first())
            assertEquals(checked, s.posts.single { it.id == "a" })
            assertEquals(4, s.posts.size)
            assertEquals(mapOf("one" to "one3", "two" to "two3"), s.next)
        }
    }
}

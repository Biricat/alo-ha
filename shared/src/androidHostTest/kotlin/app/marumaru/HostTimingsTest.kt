package app.marumaru

import app.marumaru.features.CustomFeeds
import app.marumaru.net.HttpError
import app.marumaru.net.job
import app.marumaru.ui.state.FeedUpdates
import app.marumaru.ui.state.HostTimings
import app.marumaru.ui.state.pagingOperation
import app.marumaru.net.hostRetryDelay
import app.marumaru.ui.state.readHosts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostTimingsTest {
    @Test fun queuedPagesRespectServerLimitsButOtherHostsAndManualRetriesStillWork() = runBlocking {
        var now = 1_000L
        val times = HostTimings(clock = { now })
        val release = CompletableDeferred<Unit>()
        val full = CompletableDeferred<Unit>()
        var busy = 0
        var reads = 0
        fun limited(host: String, seconds: String) {
            times.failure(host, "public", "default", 4, HttpError(429, "", "Busy", seconds))
        }
        val active = List(8) {
            launch {
                times.readPage("other$it.example") {
                    if (++busy == 8) full.complete(Unit)
                    release.await()
                    busy--
                }
            }
        }
        withTimeout(2000) { full.await() }
        val queued = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            val e = runCatching { times.readPage("busy.example:443") { reads++ } }.exceptionOrNull()
            assertEquals(429, (e as? HttpError)?.code)
        }
        assertFalse(queued.isCompleted)
        limited("BUSY.example", "300")
        limited("busy.example", "10")
        release.complete(Unit)
        queued.join()
        active.forEach { it.join() }
        assertEquals(0, reads)
        times.readPage("sibling.example") { reads++ }
        times.failure("failed.example", "public", "default", 5, null)
        times.readPage("failed.example") { reads++ }
        now += 300_000
        times.readPage("busy.example") { reads++ }
        assertEquals(3, reads)
    }

    @Test fun aRateLimitReceivedDuringAHandoffStillPausesTheServer() {
        var now = 1_000L
        var network = "wifi"
        val times = HostTimings(clock = { now }, connection = { network })
        val start = network
        network = "metered"
        val retry = HttpError(429, "", "Slow down", "300")
        times.failure("busy.example", "following", start, 340L, retry)
        times.failure("disconnected.example", "public", start, 180L, null)
        assertNull(times.lastAttempt("busy.example", "following"))
        assertTrue(times.eligible("disconnected.example"))
        now += 299_999
        assertFalse(times.eligible("busy.example:443"))
        network = start
        assertEquals(HostTimings.Outcome.Failed, times.lastAttempt("busy.example", "following")?.outcome)
        assertNull(times.lastAttempt("disconnected.example", "public"))
        assertFalse(times.eligible("busy.example"))
        now++
        assertTrue(times.eligible("busy.example"))
    }

    @Test fun pagingUsesItsOwnProductiveReadsWithoutReplacingTheFirstPage() {
        val times = HostTimings(clock = { 10L })
        val host = "one.example"
        val older = pagingOperation("following")
        times.record(host, 100, 6, operation = "following")
        assertEquals(100L, times.pageLatency(host, "following"))
        times.record(host, 810, 4, operation = older)
        assertEquals(810L, times.pageLatency(host, "following"))
        assertEquals(100L, times.estimate(host, "following"))
        times.record(host, 5, 0, operation = older)
        assertNull(times.pageLatency(host, "following"))
        assertEquals(HostTimings.Outcome.Fresh, times.lastAttempt(host, "following")?.outcome)
    }

    @Test fun unsupportedCustomSourceDoesNotPauseFollowingOnTheSameHost() {
        val now = 1_000L
        val times = HostTimings(clock = { now })
        val host = "garden.example"
        val following = job("Home", host, "following") { error("No network read expected") }
        times.record(host, 120, 3, operation = "following")
        times.failure("$host:443", "Tag", "default", 5, CustomFeeds.UnavailableSource("Unsupported tag"))
        assertNull(times.lastAttempt(host, "Tag"))
        assertEquals(120L, times.estimate(host, "following"))
        assertEquals(listOf(following), FeedUpdates().next(listOf(following), times, now))
        times.failure(host, "Tag", "default", 5, HttpError(429, "", "Busy", "300"))
        assertTrue(FeedUpdates().next(listOf(following), times, now).isEmpty())
    }

    @Test fun oneExpiredAccountCannotSuspendOtherReadsOnTheSameServer() {
        val times = HostTimings(clock = { 10L })
        val host = "one.example"
        times.record(host, 270, 2, operation = "following")
        for (error in listOf(HttpError(401, "", ""), HttpError(403, "", ""), HttpError(400, "ExpiredToken", ""))) {
            times.failure(host, "following", "default", 1, error)
            assertTrue(times.eligible(host))
            assertEquals(HostTimings.Outcome.Fresh, times.lastAttempt(host, "following")?.outcome)
        }
        times.failure(host, "following", "default", 2, HttpError(403, "", "", "180"))
        assertFalse(times.eligible(host))
        times.failure("two.example", "following", "default", 3, HttpError(429, "", ""))
        assertFalse(times.eligible("two.example"))
    }

    @Test fun hostsPortsOperationsAndConnectionsAreIndependent() {
        var connection = "wifi"
        val times = HostTimings(clock = { 1000L }, connection = { connection })
        times.record("One.example", 100, 2)
        times.record("two.example", 300, 2)
        times.record("one.example:8443", 1000, 2)
        times.record("one.example", 170, 1, operation = "following")
        assertEquals(100L, times.estimate("one.example."))
        assertEquals(170L, times.estimate("one.example", operation = "following"))
        assertEquals(1000L, times.estimate("one.example:8443"))
        assertEquals(300L, times.estimate("two.example"))
        connection = "metered"
        assertNull(times.estimate("one.example"))
        times.record("one.example", 270, 2)
        assertEquals(270L, times.estimate("one.example"))
        connection = "wifi"
        assertEquals(100L, times.estimate("one.example"))
        times.clear()
        assertNull(times.estimate("one.example"))
    }

    @Test fun defaultHttpsPortAndTrailingDotShareTimingsButOtherPortsDoNot() {
        val times = HostTimings(clock = { 10L })
        times.record("One.example.:443", 300, 2)
        times.record("one.example", 150, 2)
        times.record("one.example:8443", 450, 2)
        assertEquals(200L, times.estimate(" ONE.EXAMPLE:443 "))
        assertEquals(450L, times.estimate("one.example.:8443"))
        assertNull(times.estimate("one.example:80"))
        val hosts = listOf("One.example:443", "one.example", "one.example.", "one.example:8443")
        assertEquals(listOf("One.example:443", "one.example:8443"), times.order(hosts))
        times.record("[2001:db8::1]:443", 100, 2)
        assertEquals(100L, times.estimate("[2001:DB8::1]"))
        assertNull(times.estimate("[2001:db8::1]:8443"))
    }

    @Test fun malformedAuthoritiesAreNotKeptOrPolled() {
        val times = HostTimings(clock = { 10L })
        val bad = listOf("", "  ", ".", ":443", "user@one", "https://one", "one/p", "one#tag", "one?q",
            "two hosts", "one:", "one:0", "one:65536", "one:port", "one:443:443", "[::1")
        for (host in bad) {
            times.record(host, 50, 3)
            assertFalse(times.eligible(host))
            assertNull(times.estimate(host))
        }
        assertTrue(times.order(emptyList()).isEmpty())
        assertTrue(times.order(bad).isEmpty())
        assertEquals(listOf("one"), times.order(bad + listOf("one", "ONE:443")))
    }

    @Test fun emptyAndDuplicateOnlyPagesInformLatencyWithoutBeatingUnmeasuredHosts() {
        val times = HostTimings(clock = { 10L })
        // Both an empty page and a page consisting entirely of known IDs have zero useful posts.
        times.record("empty", 3, 0)
        times.record("duplicates", 6, 0, returned = 24)
        assertEquals(HostTimings.Outcome.Empty, times.lastAttempt("empty")?.outcome)
        assertEquals(HostTimings.Outcome.NoMatches, times.lastAttempt("duplicates")?.outcome)
        times.record("fresh", 800, 1)
        assertEquals(3L, times.estimate("empty"))
        assertEquals(6L, times.estimate("duplicates"))
        assertEquals(listOf("unknown", "empty", "duplicates"), times.order(listOf("duplicates", "empty", "unknown")))
        assertEquals("fresh", times.order(listOf("empty", "duplicates", "fresh")).first())
    }

    @Test fun respondsToChangedLatencyAndFavorsUsefulReadsOverDuplicates() {
        var now = 0L
        val times = HostTimings(clock = { now })
        val hosts = listOf("a", "b", "c")
        times.record("a", 12, 0)
        times.record("b", 70, 5)
        times.record("c", 300, 5)
        assertEquals(listOf("b", "c", "a"), times.order(hosts))
        times.record("c", 70, 5)
        times.record("b", 300, 5)
        assertEquals(listOf("c", "b", "a"), times.order(hosts))
        now += 31 * 60_000L
        assertEquals(hosts, times.order(hosts))
        assertNull(times.estimate("c"))
    }

    @Test fun errorTemporarilyRemovesOnlyThatServer() {
        var now = 0L
        val times = HostTimings(clock = { now })
        val delay = hostRetryDelay(HttpError(429, "", "Slow down", "120"))
        times.record("a", 10, 0, failed = true, retryAfterMs = delay)
        now += 119_999L
        assertFalse(times.eligible("A"))
        assertEquals(listOf("a:8800", "b"), times.order(listOf("a", "a:8800", "b")))
        assertNull(times.estimate("a"))
        now++
        assertTrue(times.eligible("a"))
        times.record("a", 500, 0, failed = true)
        times.clear()
        assertTrue(times.eligible("a"))
    }

    @Test fun fastFailuresCannotImproveOrProlongSuccessfulReadings() {
        var now = 0L
        val times = HostTimings(clock = { now })
        times.record("a", 900, 1)
        times.record("b", 600, 1)
        val score = times.priority("a", "trends")
        now = 30 * 60_000L - 60_001
        times.record("A.:443", 1, 8, failed = true)
        assertEquals(900L, times.estimate("a"))
        assertEquals(HostTimings.Outcome.Failed, times.lastAttempt("a")?.outcome)
        assertEquals(1L, times.lastAttempt("a")?.elapsedMs)
        assertTrue(times.priority("a", "trends") > score)
        assertEquals(listOf("b"), times.order(listOf("a", "b")))
        now += 60_000
        assertEquals(score, times.priority("a", "trends"))
        assertEquals(listOf("b", "a"), times.order(listOf("a", "b")))
        now++ // Exactly 30 minutes since the last success, despite a recent error.
        assertNull(times.estimate("a"))
        assertEquals(0, times.priority("a", "trends"))
        times.record("a", 120, 2)
        assertEquals(120L, times.estimate("a"))
    }

    @Test fun rateLimitsSpanOperationsAndConnectionsAndAccountResetDropsAllHistory() {
        var now = 1_000L
        val times = HostTimings(clock = { now })
        val hosts = listOf("a", "b", "c", "d")
        assertEquals(hosts, times.order(hosts))
        times.record("a", 125, 3, operation = "following", connectionClass = "wifi")
        times.record("A:443", 10, 0, failed = true, retryAfterMs = 180_000, operation = "public")
        now += 30_000
        times.record("a.", 20, 0, failed = true)
        now += 90_000
        assertFalse(times.eligible("a"))
        assertTrue(times.eligible("a:8443"))
        assertTrue(times.order(listOf("a"), "following", "metered").isEmpty())
        times.clear()
        assertTrue(times.eligible("a"))
        assertNull(times.estimate("a", "following", "wifi"))
        assertEquals(hosts, times.order(hosts))
    }

    @Test fun rotationDoesNotStarvePreviouslySlowHosts() {
        val times = HostTimings(clock = { 10L })
        val hosts = (1..18).map { "server$it" }
        hosts.forEachIndexed { i, h -> times.record(h, (i + 1) * 200L, 2) }
        val early = mutableSetOf<String>()
        repeat(hosts.size) {
            val ordered = times.order(hosts + hosts)
            assertEquals(hosts.size, ordered.size)
            assertEquals(hosts.toSet(), ordered.toSet())
            assertEquals(hosts.take(2), ordered.take(2))
            early += ordered.take(3)
            // Other networks receive their own three slots between passes.
            times.order(hosts.map { "other-$it" })
        }
        assertEquals(hosts.toSet(), early)
    }

    @Test fun quickHostsLandWhileSlowHostIsPendingAndStaleResultsAreDropped() = runBlocking {
        val slow = CompletableDeferred<Unit>()
        val ready = CompletableDeferred<Unit>()
        val shown = mutableListOf<String>()
        var active = true
        var busy = 0
        var peak = 0
        val slots = Semaphore(2)
        val task = launch {
            readHosts(listOf("slow", "first", "next"), slots, { active }, { host ->
                busy++
                peak = maxOf(peak, busy)
                if (host == "slow") slow.await()
                busy--
                host
            }) { _, host ->
                shown += host
                if (host == "next") ready.complete(Unit)
            }
        }
        withTimeout(2000) { ready.await() }
        assertEquals(listOf("first", "next"), shown)
        active = false
        slow.complete(Unit)
        task.join()
        assertEquals(listOf("first", "next"), shown)
        assertEquals(2, peak)
        assertEquals(2, slots.availablePermits)
    }
}

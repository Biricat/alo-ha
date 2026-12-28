package app.marumaru

import app.marumaru.net.HttpError
import app.marumaru.ui.state.HostTimings
import app.marumaru.ui.state.hostRetryDelay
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

    @Test fun rotationDoesNotStarvePreviouslySlowHosts() {
        val times = HostTimings(clock = { 10L })
        val hosts = (1..18).map { "server$it" }
        hosts.forEachIndexed { i, h -> times.record(h, (i + 1) * 200L, 2) }
        val early = mutableSetOf<String>()
        repeat(hosts.size) {
            val ordered = times.order(hosts + hosts)
            assertEquals(hosts.size, ordered.size)
            assertEquals(hosts.toSet(), ordered.toSet())
            early += ordered.take(4)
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

package app.marumaru

import app.marumaru.net.Page
import app.marumaru.net.job
import app.marumaru.ui.state.FirstPages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FirstPagesTest {
    private fun source(key: String = "alice", host: String? = "one.example", operation: String = "following") =
        job("Timeline", host, operation, key) { error("No network") }

    @Test fun twoReadersCanShareTransportAndLeaveIndependently() = runBlocking {
        val first = FirstPages(this)
        val start = CompletableDeferred<Unit>()
        val result = CompletableDeferred<Page>()
        var calls = 0
        val a = async { first.read(1, source()) { calls++; start.complete(Unit); result.await() } }
        start.await()
        val b = async(start = CoroutineStart.UNDISPATCHED) { first.read(1, source()) { error("Duplicate load") } }
        a.cancelAndJoin()
        result.complete(Page(emptyList(), "page2"))
        assertEquals("page2", b.await().next)
        assertEquals(1, calls)
        // A later pull always performs a fresh read.
        assertEquals("later", first.read(1, source()) { Page(emptyList(), "later") }.next)
    }

    @Test fun aDeltaCannotStandInForAnInitialPageOrADifferentPosition() = runBlocking {
        val first = FirstPages(this)
        val result = CompletableDeferred<Page>()
        val one = async(start = CoroutineStart.UNDISPATCHED) { first.read(1, source(), "300") { result.await() } }
        val shared = async(start = CoroutineStart.UNDISPATCHED) {
            first.read(1, source(), "300") { error("Matching check should join") }
        }
        kotlinx.coroutines.withTimeout(2000) {
            for (since in listOf(null, "301")) {
                val page = first.read(1, source(), since) { Page(emptyList(), "own") }
                assertEquals("own", page.next)
            }
        }
        result.complete(Page(emptyList(), null, "302"))
        assertEquals("302", one.await().newest)
        assertSame(one.await(), shared.await())
    }

    @Test fun identityHostOperationAndGenerationAreIndependentEvenWhenLabelsMatch() = runBlocking {
        val first = FirstPages(this)
        val start = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val waiting = async {
            first.read(2, source()) {
                try { start.complete(Unit); awaitCancellation() } finally { cancelled.complete(Unit) }
            }
        }
        start.await()
        val cases = listOf(2L to source("bob"), 2L to source(host = "two.example"), 2L to source(operation = "public"),
            2L to source(host = null), 3L to source())
        for ((generation, job) in cases) {
            val page = kotlinx.coroutines.withTimeout(1000) { first.read(generation, job) { Page(emptyList(), "own") } }
            assertEquals("own", page.next)
        }
        waiting.cancelAndJoin()
        kotlinx.coroutines.withTimeout(1000) { cancelled.await() }
    }
}

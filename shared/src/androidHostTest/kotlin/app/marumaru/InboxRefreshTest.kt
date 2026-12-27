package app.marumaru

import app.marumaru.ui.state.InboxRefresh
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxRefreshTest {
    @Test fun expirationBeforeStartSkipsTheCheckAndCompletesOnce() = runBlocking {
        val calls = mutableListOf<Boolean>()
        var started = false
        val run = InboxRefresh(this, { calls.add(true) }, { calls.add(false) }) { started = true }
        run.expire()
        run.start()
        run.expire()
        yield()
        assertEquals(false, started)
        assertEquals(listOf(false), calls)
    }

    @Test fun anExpiredRequestCanFinishCleanupWithoutCompletingTheTaskAgain() = runBlocking {
        val calls = mutableListOf<Boolean>()
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        supervisorScope {
            val run = InboxRefresh(this, { calls.add(true) }, { calls.add(false) }) {
                try {
                    entered.complete(Unit)
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { finish.await() }
                    stopped.complete(Unit)
                }
            }
            run.start()
            entered.await()
            run.expire()
            assertEquals(listOf(false), calls)
            finish.complete(Unit)
        }
        assertTrue(stopped.isCompleted)
        assertEquals(listOf(false), calls)
    }

    @Test fun successAndFailureEachBeatALateExpiration() = runBlocking {
        for (ok in listOf(true, false)) {
            val calls = mutableListOf<Boolean>()
            lateinit var run: InboxRefresh
            supervisorScope {
                run = InboxRefresh(this, { calls.add(true) }, { calls.add(false) }) { check(ok) }
                run.start()
                run.start()
            }
            run.expire()
            assertEquals(listOf(ok), calls)
        }
    }
}

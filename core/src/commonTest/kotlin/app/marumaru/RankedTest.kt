package app.marumaru

import app.marumaru.ai.Ranked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class RankedTest {
    @Test fun servesTheMostUrgentFirstAndSkipsWhoGaveUp() = runBlocking {
        val q = Ranked(1); val gate = CompletableDeferred<Unit>(); val order = mutableListOf<Int>()
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { q.run(0) { gate.await() } }
            val waiting = listOf(50, 3, 20, 3).map { p -> launch(start = CoroutineStart.UNDISPATCHED) { q.run(p) { order += p } } }
            waiting[2].cancel(); waiting[2].join()
            gate.complete(Unit)
        }
        assertEquals(listOf(3, 3, 50), order)
        q.run(9) { order += 9 } // the place is free again
        assertEquals(9, order.last())
    }
}

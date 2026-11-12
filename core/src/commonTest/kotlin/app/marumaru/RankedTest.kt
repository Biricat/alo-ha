package app.marumaru

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class RankedTest {
    @Test fun lowestPriorityGoesFirstThenFirstCome() = runTest {
        val gate = Classify.Ranked(1)
        val order = mutableListOf<String>()
        val hold = CompletableDeferred<Unit>()
        launch { gate.run(0) { hold.await() } }
        yield()
        for ((name, p) in listOf("c" to 5, "a" to 1, "b" to 3, "a2" to 1)) { launch { gate.run(p) { order += name } }; yield() }
        hold.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("a", "a2", "b", "c"), order)
    }
}

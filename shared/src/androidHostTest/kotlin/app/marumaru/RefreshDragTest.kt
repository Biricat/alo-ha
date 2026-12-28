package app.marumaru

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.yield
import org.junit.Assert.assertTrue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import app.marumaru.ui.components.RefreshDrag
import app.marumaru.ui.screens.reactionChanged
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshDragTest {
    private val touch = NestedScrollSource.UserInput
    private fun RefreshDrag.down(y: Float) = onPostScroll(Offset.Zero, Offset(8f, y), touch)
    private fun RefreshDrag.up(y: Float) = onPreScroll(Offset(8f, -y), touch)

    @Test fun shortAndCancelledPullsNeverRequestOrConsumeHorizontalMotion() = runBlocking {
        val drag = RefreshDrag(100f, this, true, {}, { error("unexpected refresh") })
        assertEquals(Offset.Zero, drag.onPostScroll(Offset.Zero, Offset(0f, 120f), NestedScrollSource.SideEffect))
        assertEquals(Offset(0f, 45f), drag.down(45f))
        assertEquals(Offset(0f, -45f), drag.up(80f))
        assertEquals(Velocity.Zero, drag.onPreFling(Velocity(450f, -600f)))
        drag.down(99f)
        drag.onPreFling(Velocity.Zero)
        assertEquals(0f, drag.distanceFraction)
        drag.down(120f)
        drag.cancelDrag()
        drag.onPreFling(Velocity.Zero)
        assertEquals(0f, drag.distanceFraction)
    }

    @Test fun recrossingThresholdGivesOneCueAndOnlyOneRequestUntilFinished() = runBlocking {
        var cues = 0
        var requests = 0
        val drag = RefreshDrag(100f, this, true, { cues++ }, { requests++ })
        drag.down(150f)
        drag.up(80f)
        drag.down(30f)
        assertEquals(1, cues)
        assertEquals(Velocity(0f, 120f), drag.onPreFling(Velocity(270f, 120f)))
        drag.down(120f)
        drag.onPreFling(Velocity.Zero)
        assertEquals(1, requests)
        drag.setRefreshing(false)
        assertEquals(0f, drag.distanceFraction)
        drag.down(120f)
        drag.up(40f)
        drag.onPreFling(Velocity.Zero)
        assertEquals(1, requests)
        assertEquals(2, cues)
    }

    @Test fun aSecondPullCatchesTheSpringAtItsCurrentPosition() {
        for (atMillis in listOf(50L, 130L)) {
            val clock = BroadcastFrameClock()
            runBlocking(clock) {
                val drag = RefreshDrag(100f, this, false, {}, { error("unexpected refresh") })
                drag.down(90f)
                drag.onPreFling(Velocity.Zero)
                yield()
                clock.sendFrame(0L)
                yield()
                clock.sendFrame(atMillis * 1_000_000)
                yield()
                val before = drag.distanceFraction
                assertTrue(before > 0f && before < .9f)
                drag.down(5f)
                clock.sendFrame(300_000_000L)
                yield()
                assertEquals(before + .05f, drag.distanceFraction, .001f)
                drag.up(110f)
                drag.cancelDrag()
            }
        }
    }

    @Test fun releasedMarkAdvancesBeforeTheRequestAndResetsOnTheNextPull() = runBlocking {
        var requests = 0
        lateinit var drag: RefreshDrag
        drag = RefreshDrag(100f, this, false, {}) {
            assertTrue(drag.round(0f) > 0f)
            requests++
        }
        drag.down(100f)
        assertEquals(0f, drag.round(.4f))
        drag.onPreFling(Velocity.Zero)
        assertEquals(1, requests)
        assertTrue(drag.round(.99f) in 0f..0.05f)
        drag.setRefreshing(false)
        drag.up(10f)
        assertEquals(0f, drag.round(.4f))
        drag.up(100f)
        drag.cancelDrag()
    }

    @Test fun reducedMotionDoesNotAdvanceTheMarkOnRelease() = runBlocking {
        val drag = RefreshDrag(100f, this, true, {}, {})
        drag.down(110f)
        drag.onPreFling(Velocity.Zero)
        assertEquals(0f, drag.round(.5f))
    }

    @Test fun onlyChangedReactionsGiveFeedback() {
        val cues = mutableListOf<HapticFeedbackType>()
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { cues.add(hapticFeedbackType) }
        }
        feedback.reactionChanged(false, false)
        feedback.reactionChanged(false, true)
        feedback.reactionChanged(true, false)
        assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff), cues)
    }
}

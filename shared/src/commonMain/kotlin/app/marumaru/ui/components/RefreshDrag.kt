package app.marumaru.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Consume only unscrolled vertical motion. A reverse drag pays back the pull before the list moves. */
internal class RefreshDrag(
    private val threshold: Float,
    private val scope: CoroutineScope,
    private val still: Boolean,
    private val thresholdFeedback: () -> Unit,
    private val request: () -> Unit,
) : NestedScrollConnection {
    private var distance by mutableFloatStateOf(0f)
    private var returnJob: Job? = null
    private var busy = false
    private var releasePhase by mutableFloatStateOf(0f)
    private var cued = false
    private var dragging by mutableStateOf(false)

    // Advance the mark as soon as the gesture commits, even when ready rows arrive
    // before the loading animation starts. Keep turning forwards as the spring returns.
    fun round(progress: Float): Float = when {
        still || dragging -> 0f
        releasePhase == 0f -> progress
        else -> (releasePhase + progress) % 1f
    }

    val distanceFraction: Float get() {
        val pull = distance / threshold
        val extra = (pull - 1f).coerceAtLeast(0f)
        return if (pull <= 1f) pull else 1f + extra / (1f + 2f * extra)
    }

    private fun move(y: Float): Offset {
        if (busy || y == 0f || distance <= 0f && y < 0f) return Offset.Zero
        returnJob?.cancel()
        dragging = true
        releasePhase = 0f
        val before = distance
        distance = (before + y).coerceAtLeast(0f)
        if (!cued && distance >= threshold) {
            cued = true
            thresholdFeedback()
        }
        return Offset(0f, distance - before)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        if (source == NestedScrollSource.UserInput && available.y < 0f) move(available.y) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (source == NestedScrollSource.UserInput && available.y > 0f) move(available.y) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!dragging) return Velocity.Zero
        val consume = distance > 0f
        val refresh = distance >= threshold && !busy
        dragging = false
        cued = false
        busy = refresh
        if (refresh && !still) releasePhase = 0.02f
        settle(if (refresh) threshold else 0f)
        if (refresh) request()
        return if (consume) Velocity(0f, available.y) else Velocity.Zero
    }

    fun setRefreshing(value: Boolean) {
        if (busy == value) return
        busy = value
        dragging = false
        cued = false
        settle(if (value) threshold else 0f)
    }

    fun cancelDrag() {
        if (!dragging) return
        dragging = false
        cued = false
        settle(0f)
    }

    private fun settle(target: Float) {
        returnJob?.cancel()
        if (still || distance == target) {
            distance = target
            return
        }
        returnJob = scope.launch {
            animate(distance, target, animationSpec = spring(dampingRatio = 1f, stiffness = 650f)) { value, _ ->
                distance = value.coerceAtLeast(0f)
            }
            if (target == 0f) releasePhase = 0f
        }
    }
}

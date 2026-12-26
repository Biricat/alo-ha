// Adapted from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// One measured sheet and release path for the handle, content, Back, and outside tap.
package app.marumaru.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.marumaru.ui.platform.BackHandler
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.platform.reduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private class SheetMotion(val scope: CoroutineScope, val speed: Float, val still: Boolean, val dismiss: () -> Unit) {
    var height by mutableFloatStateOf(0f)
    var offset by mutableFloatStateOf(0f)
    var moving by mutableStateOf(false)
    private var settle: Job? = null
    private var closing = false

    fun measure(size: Float) {
        if (size <= 0f || height == size) return
        val first = height == 0f
        height = size
        if (first && !still) {
            offset = size
            move(false)
        } else if (closing) move(true)
    }

    fun catch() {
        settle?.cancel()
        moving = false
        closing = false
    }

    fun drag(delta: Float): Float {
        val old = offset
        val next = (old + delta).coerceIn(0f, height)
        if (old == next) return 0f
        catch()
        offset = next
        return next - old
    }

    fun release(velocity: Float) {
        val hide = if (kotlin.math.abs(velocity) >= speed) velocity > 0 else offset > height * .28f
        move(hide, velocity)
    }

    fun move(hide: Boolean, velocity: Float = 0f) {
        catch()
        closing = hide
        val end = if (hide) height else 0f
        settle = scope.launch {
            if (!still && end != offset) {
                moving = true
                animate(offset, end, velocity, spring(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = .5f)) { value, _ ->
                    offset = value.coerceIn(0f, height)
                }
            }
            moving = false
            offset = end
            if (hide) dismiss()
        }
    }

    // The list can scroll up only after the sheet returns to the top. Pull down only at list start.
    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource) =
            if (source == NestedScrollSource.UserInput && available.y < 0) Offset(0f, drag(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            if (source == NestedScrollSource.UserInput && available.y > 0) Offset(0f, drag(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (offset <= 0f || moving) return Velocity.Zero
            release(available.y)
            return Velocity(0f, available.y)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = onPreFling(available)
    }
}

@Composable
internal fun AdaptiveSheet(
    isTabletUi: Boolean,
    enableImplicitDismiss: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val speed = with(LocalDensity.current) { 480.dp.toPx() }
    val still = reduceMotion()
    val close by rememberUpdatedState(onDismissRequest)
    val motion = remember(scope, speed, still, isTabletUi) { SheetMotion(scope, speed, still) { close() } }
    val leave = { if (isTabletUi) close() else motion.move(true) }
    BackHandler(enabled = enableImplicitDismiss, onBack = leave)
    val keyboard = if (iosNavigation) Modifier else Modifier.imePadding()
    Box(Modifier.fillMaxSize().statusBarsPadding().then(keyboard), contentAlignment = if (isTabletUi) Alignment.Center else Alignment.BottomCenter) {
        if (enableImplicitDismiss) Box(
            Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClick = leave).clearAndSetSemantics {},
        )
        val radius = if (iosNavigation) 22.dp else 28.dp
        val gestures = if (isTabletUi || !enableImplicitDismiss) Modifier else Modifier
            .nestedScroll(motion.scroll)
            .draggable(
                state = rememberDraggableState { motion.drag(it) },
                orientation = Orientation.Vertical,
                startDragImmediately = motion.moving,
                onDragStarted = { motion.catch() },
                onDragStopped = { motion.release(it) },
            )
        val placement = if (isTabletUi) Modifier.navigationBarsPadding().padding(16.dp) else Modifier
            .onSizeChanged { motion.measure(it.height.toFloat()) }
            .graphicsLayer { translationY = motion.offset }
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).then(placement).then(gestures).then(modifier)
                .semantics { if (enableImplicitDismiss) dismiss { leave(); true } },
            shape = if (isTabletUi) RoundedCornerShape(radius) else RoundedCornerShape(topStart = radius, topEnd = radius),
            color = if (iosNavigation) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!isTabletUi && enableImplicitDismiss) Box(
                    Modifier.padding(vertical = if (iosNavigation) 8.dp else 12.dp)
                        .size(if (iosNavigation) 36.dp else 32.dp, if (iosNavigation) 5.dp else 4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .46f), CircleShape),
                )
                content()
            }
        }
    }
}

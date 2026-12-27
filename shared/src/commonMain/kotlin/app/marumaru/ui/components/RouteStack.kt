package app.marumaru.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.marumaru.ui.platform.PredictiveBackHandler
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.screens.LocalCovered
import app.marumaru.ui.state.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** Editors wait for the incoming screen to settle before asking the OS to present the keyboard. */
internal val LocalRouteEntering = compositionLocalOf { false }

private val Settle = spring<Float>(dampingRatio = 1f, stiffness = 950f, visibilityThreshold = 0.002f)
private val Slide = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val Sheet = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** A gesture that catches a half-open screen owns the remaining travel, including reversals. */
internal fun backProgress(origin: Float, fraction: Float) =
    origin.coerceIn(0f, 1f) * (1f - fraction.coerceIn(0f, 1f))

/**
 * Keep each route in its original composition so Back restores scroll, drafts and loaded content.
 * Only retain a popped screen for a single Back. Stack resets and in-place link resolutions are immediate.
 */
@Composable
internal fun RouteStack(stack: List<Route>, onBack: () -> Unit, content: @Composable (Route) -> Unit) {
    var shown by remember { mutableStateOf(stack) }
    val leaving = shown.size == stack.size + 1 && shown.dropLast(1) == stack && shown.last() !is Route.YouTube
    val layers = if (leaving) shown else stack
    val entering = stack.size == shown.size + 1
    if (!leaving && shown != stack) SideEffect { shown = stack }
    if (layers.isEmpty()) return

    val still = reduceMotion()
    val viewport = LocalWindowInfo.current.containerSize
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val sheet = layers.last() is Route.Compose
    val media = layers.last() is Route.MediaOf
    // Reversing a push before it lands reuses the same progress, including on the first screen.
    val progress = remember(layers.size, layers.last()) { Animatable(if (entering) 0f else 1f) }
    var arrived by remember(progress) { mutableStateOf(!entering) }
    var tracking by remember(progress) { mutableStateOf(false) }
    var releaseVelocity by remember(progress) { mutableStateOf<Float?>(null) }
    val current by rememberUpdatedState(if (leaving) null else progress)
    val scope = rememberCoroutineScope()

    // Register before the screens so an editor with unsaved changes gets first refusal.
    // Keep the stack (including LocalCovered) untouched until the system commits the swipe.
    PredictiveBackHandler { events ->
        val clock = TimeSource.Monotonic.markNow()
        val tracker = VelocityTracker()
        var origin: Float? = null
        try {
            events.collect { back ->
                if (current !== progress || still || layers.last() is Route.YouTube) return@collect
                // Catch a push or a cancelled swipe where it is, without easing under the finger.
                val start = origin ?: progress.value.also { origin = it }
                val p = backProgress(start, back)
                tracking = true
                tracker.addPosition(clock.elapsedNow().inWholeMilliseconds, Offset(p, 0f))
                progress.snapTo(p)
            }
        } catch (cancelled: CancellationException) {
            // The event collector itself has been cancelled. Restore from its last frame in
            // the screen's scope, where another swipe can immediately interrupt the spring.
            if (origin != null && current === progress) scope.launch(start = CoroutineStart.UNDISPATCHED) {
                tracking = false
                progress.animateTo(1f, Settle, initialVelocity = tracker.calculateVelocity().x.coerceIn(0f, 8f))
                arrived = true
            }
            throw cancelled
        }
        if (current === progress) {
            if (origin != null) releaseVelocity = tracker.calculateVelocity().x.coerceIn(-8f, 0f)
            onBack()
        }
    }
    LaunchedEffect(progress, leaving, still) {
        if (!leaving) {
            // The same route can reopen before its exit finishes. Reuse the current frame,
            // discarding the previous swipe's momentum and input shield.
            tracking = false
            releaseVelocity = null
            if (arrived && progress.value == 1f) return@LaunchedEffect
        }
        val duration = when {
            still -> 95
            media -> if (leaving) 130 else 170
            iosNavigation -> if (leaving) 240 else 290
            else -> if (leaving) 160 else 210
        }
        val velocity = releaseVelocity
        if (!leaving && arrived && !still) {
            progress.animateTo(1f, Settle)
        } else if (leaving && !still && velocity != null) {
            progress.animateTo(0f, Settle, initialVelocity = velocity)
        } else {
            progress.animateTo(if (leaving) 0f else 1f, tween(duration, easing = if (sheet && !still) Sheet else Slide))
        }
        if (leaving) shown = stack else arrived = true
    }

    layers.forEachIndexed { index, route ->
        val front = index == layers.lastIndex
        val behind = index == layers.lastIndex - 1
        val covered = index != stack.lastIndex
        // Embedded YouTube players can't be paused when another screen covers them.
        if (covered && route is Route.YouTube) return@forEachIndexed
        key(index, route) {
            CompositionLocalProvider(
                LocalCovered provides covered,
                LocalRouteEntering provides (front && !leaving && !arrived),
            ) {
                if (front && iosNavigation && !still && !media) {
                    Box(Modifier.fillMaxSize().drawBehind {
                        val p = progress.value.coerceIn(0f, 1f)
                        if (p < 1f) drawRect(Color.Black.copy(alpha = p * 0.14f))
                    })
                }
                Surface(
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        val remaining = 1f - p
                        alpha = when {
                            !front -> if (behind && (media || p < 1f)) 1f else 0f
                            still || media || !iosNavigation -> p
                            else -> 1f
                        }
                        translationX = when {
                            still || media || sheet -> 0f
                            front -> direction * remaining * (if (iosNavigation) viewport.width.toFloat() else 32.dp.toPx())
                            behind && iosNavigation -> -direction * p * viewport.width * 0.22f
                            else -> 0f
                        }
                        translationY = if (front && sheet && !still) remaining * (if (iosNavigation) viewport.height.toFloat() else 56.dp.toPx()) else 0f
                    }.then(if (covered) Modifier.clearAndSetSemantics {} else Modifier),
                    color = if (route is Route.MediaOf) Color.Transparent else MaterialTheme.colorScheme.surface,
                ) {
                    // Resize only the content. The route must still paint behind a moving keyboard,
                    // or the previous screen and its controls can show through during dismissal.
                    Box(Modifier.fillMaxSize().imePadding()) { content(route) }
                }
            }
        }
    }
    if (leaving || tracking) {
        // Don't let a second tap activate either screen during a swipe or a pop.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
    }
}

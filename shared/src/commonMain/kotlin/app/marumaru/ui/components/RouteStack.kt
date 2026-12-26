package app.marumaru.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.screens.LocalCovered
import app.marumaru.ui.state.Route

/** Editors wait for the incoming screen to settle before asking the OS to present the keyboard. */
internal val LocalRouteEntering = compositionLocalOf { false }

private val Slide = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val Sheet = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/**
 * Keep each route in its original composition so Back restores scroll, drafts and loaded content.
 * Only retain a popped screen for a single Back. Stack resets and in-place link resolutions are immediate.
 */
@Composable
internal fun RouteStack(stack: List<Route>, content: @Composable (Route) -> Unit) {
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
    val progress = remember(layers.size) { Animatable(if (entering) 0f else 1f) }
    val arrived by remember(progress) { derivedStateOf { progress.value == 1f } }
    LaunchedEffect(progress, leaving, still) {
        if (!leaving && arrived) return@LaunchedEffect
        val duration = when {
            still -> 95
            media -> if (leaving) 130 else 170
            iosNavigation -> if (leaving) 240 else 290
            else -> if (leaving) 160 else 210
        }
        progress.animateTo(if (leaving) 0f else 1f, tween(duration, easing = if (sheet && !still) Sheet else Slide))
        if (leaving) shown = stack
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
                        val p = progress.value
                        if (p < 1f) drawRect(Color.Black.copy(alpha = p * 0.14f))
                    })
                }
                Surface(
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val p = progress.value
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
                    }.imePadding().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier),
                    color = if (route is Route.MediaOf) Color.Transparent else MaterialTheme.colorScheme.surface,
                ) {
                    content(route)
                }
            }
        }
    }
    if (leaving) {
        // Don't let a second tap activate a control on the departing screen.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
    }
}

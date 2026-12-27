package app.marumaru.ui.components

import app.marumaru.i18n.uiText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import app.marumaru.ui.platform.iosNavigation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.config.Brand
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.screens.LocalCovered
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.main
import app.marumaru.ui.theme.markHasColors
import kotlinx.coroutines.delay

/** Only the visible page's pull drives the shared Home header. */
@Stable
class HeaderRefresh {
    internal var pull by mutableStateOf<RefreshDrag?>(null)
    internal var refreshing by mutableStateOf(false)
}

@Composable
fun RefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    header: HeaderRefresh? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val still = reduceMotion()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onRefresh)
    val threshold = with(LocalDensity.current) { (if (iosNavigation) 120.dp else 152.dp).toPx() }
    var released by remember { mutableStateOf(false) }
    val state = remember(threshold, still, haptic) {
        RefreshDrag(threshold, scope, still,
            thresholdFeedback = { haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
            request = { released = true; latest() },
        )
    }
    // Home already gives feedback during the drag. Let its header settle as soon as posts land.
    // Standalone indicators still need a brief appearance for a cache hit.
    LaunchedEffect(released, header) {
        if (released) {
            if (header == null) delay(260L)
            released = false
        }
    }
    val busy = isRefreshing || (released && header == null)
    val covered = LocalCovered.current
    SideEffect {
        if (covered) state.cancelDrag()
        state.setRefreshing(busy)
    }
    val lift = remember { Animatable(1f) }
    if (header != null) {
        DisposableEffect(header, state) {
            header.pull = state
            onDispose {
                if (header.pull === state) {
                    header.pull = null
                    header.refreshing = false
                }
            }
        }
        SideEffect { header.refreshing = busy }
        LaunchedEffect(busy) {
            lift.animateTo(if (busy) 0f else 1f, tween(if (still) 0 else 180))
        }
    }
    val gap = 60.dp
    Box(modifier.clipToBounds().then(if (covered) Modifier else Modifier.nestedScroll(state))) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationY = when {
                header == null -> gap.toPx() * state.distanceFraction
                still -> 0f
                else -> 14.dp.toPx() * state.distanceFraction * lift.value
            }
        }, content = content)
        if (header == null) {
            Refreshing(state, busy, still, Modifier.align(Alignment.TopCenter).size(42.dp).graphicsLayer {
                val distance = state.distanceFraction
                translationY = (gap.toPx() * distance - size.height) / 2f
                alpha = eased(distance / 0.55f)
            })
        }
    }
}

/** Keep the title measured throughout the gesture so the mark travels to the exact center, even for long names. */
@Composable
fun LogoName(refresh: HeaderRefresh, modifier: Modifier = Modifier) {
    val state = refresh.pull
    val still = reduceMotion()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val spacing = 5.dp
    var wordWidth by remember { mutableIntStateOf(0) }
    Box(modifier.height(56.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
            Box(Modifier.size(34.dp).graphicsLayer {
                val pull = state?.distanceFraction ?: 0f
                val travel = eased((pull - 0.18f) / 0.63f)
                if (!still) {
                    translationX = direction * travel * (wordWidth + spacing.toPx()) / 2f
                    scaleX = 1f + 0.3f * travel + 0.1f * (pull - 1f).coerceIn(0f, 0.6f)
                    scaleY = scaleX
                }
            }) {
                Icon(
                    Ix.Mark, null, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - shown(state?.distanceFraction ?: 0f) },
                    tint = if (markHasColors) Color.Unspecified else MaterialTheme.colorScheme.main,
                )
                if (state != null) Refreshing(state, refresh.refreshing, still, Modifier.fillMaxSize())
            }
            Text(
                if (still && refresh.refreshing) uiText.refreshing else Brand.NAME,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).onSizeChanged { wordWidth = it.width }.graphicsLayer {
                    val fade = if (still) 0f else eased((state?.distanceFraction ?: 0f) / 0.28f)
                    alpha = 1f - fade
                    translationY = -6.dp.toPx() * fade
                },
            )
        }
    }
}

@Composable
private fun Refreshing(state: RefreshDrag, refreshing: Boolean, still: Boolean, modifier: Modifier) {
    val visible by remember(state) { derivedStateOf { state.distanceFraction > 0f } }
    if (!visible) return
    val round = remember(state) { Animatable(0f) }
    LaunchedEffect(state, refreshing, still) {
        if (refreshing && !still) {
            round.snapTo(0f)
            round.animateTo(1f, infiniteRepeatable(tween(REFRESH_ROUND, easing = LinearEasing)))
        }
    }
    RefreshMark(
        pull = { if (still) 1f else state.distanceFraction },
        round = { if (still) 0f else round.value },
        dark = MaterialTheme.colorScheme.background.luminance() < 0.5f,
        modifier = modifier.graphicsLayer { alpha = shown(state.distanceFraction) }
            .then(if (refreshing) Modifier.progressSemantics().semantics { contentDescription = uiText.refreshing } else Modifier),
    )
}

private fun shown(pull: Float) = eased(pull / 0.06f)

/** 0 to 1, starting and ending gently. */
fun eased(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Draws in a square 100 by 100, whatever size it comes out at: for [RefreshMark]. */
inline fun DrawScope.inHundred(crossinline draw: DrawScope.() -> Unit) = scale(size.minDimension / 100f, size.minDimension / 100f, Offset.Zero) { draw() }

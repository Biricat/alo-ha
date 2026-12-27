package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import androidx.lifecycle.compose.currentStateAsState
import app.marumaru.ui.platform.imageModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** A fast reversal towards the resting position cancels even a long swipe. */
internal fun dismissMedia(distance: Float, height: Int, velocity: Float, density: Float): Boolean {
    if (height <= 0 || abs(distance) < 12f * density) return false
    if (abs(velocity) > 1100f * density) return distance * velocity > 0f
    return abs(distance) >= height * 0.2f
}

/** Full-screen photos (pinch or double-tap to zoom, swipe between them) and video playback. */
@Composable
fun MediaViewer(vm: FeedViewModel, post: Post, start: Int, coverSensitive: Boolean) {
    var conceal by remember(post.id) { mutableStateOf(coverSensitive) }
    fun hidden(m: Media) = conceal && post.hidesMedia(m, true, emptySet())
    val uri = LocalUriHandler.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (post.media.size - 1).coerceAtLeast(0))) { post.media.size }
    var zoomPage by rememberSaveable(post.id) { mutableStateOf<Int?>(null) }
    val zoomed = zoomPage == pager.settledPage
    var reading by remember(pager.currentPage) { mutableStateOf(false) }
    val still = reduceMotion()
    val covered = LocalCovered.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed = lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    var drag by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val showControls by remember { derivedStateOf { drag == 0f } }
    val scope = rememberCoroutineScope()

    // Move in screen pixels. Read the offset only in draw/layer callbacks while the finger moves.
    Box(
        Modifier.fillMaxSize().drawBehind {
            val fade = (1f - abs(drag) / (size.height * 0.5f)).coerceIn(0.2f, 1f)
            drawRect(Color.Black.copy(alpha = fade))
        }.pointerInput(zoomed, covered, still, reading) {
            if (zoomed || covered || reading) {
                settling?.cancel()
                drag = 0f
                return@pointerInput
            }
            val tracker = VelocityTracker()
            fun restore(velocity: Float) {
                settling?.cancel()
                if (still) drag = 0f else settling = scope.launch {
                    animate(drag, 0f, initialVelocity = velocity, animationSpec = spring(stiffness = 550f)) { y, _ -> drag = y }
                }
            }
            detectVerticalDragGestures(
                onDragStart = {
                    settling?.cancel()
                    tracker.resetTracking()
                },
                onVerticalDrag = { change, delta ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    drag += delta
                },
                onDragCancel = { restore(0f) },
                onDragEnd = {
                    val velocity = tracker.calculateVelocity().y
                    if (dismissMedia(drag, size.height, velocity, density)) {
                        // Continue the throw through the route's short fade, without delaying back.
                        if (!still) settling = scope.launch {
                            val target = drag + sign(drag) * size.height * 0.2f
                            animate(drag, target, animationSpec = tween(150, easing = LinearOutSlowInEasing)) { y, _ -> drag = y }
                        }
                        vm.pop()
                    } else restore(velocity)
                },
            )
        },
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = drag }, userScrollEnabled = !zoomed) { i ->
            val m = post.media[i]
            if (hidden(m)) {
                Box(Modifier.fillMaxSize().clickable { conceal = false }, contentAlignment = Alignment.Center) {
                    Text(uiText.sensitiveTapToShow, color = Color.White)
                }
            } else if (vm.savingData && pager.settledPage != i) {
                // An adjacent page composed in advance is not a request for the original.
                m.preview?.let { AsyncImage(post.imageModel(it), m.alt, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            } else if (!m.video) {
                ZoomableImage(post, m) { zoom ->
                    if (zoom) {
                        reading = false
                        zoomPage = i
                    } else if (zoomPage == i) zoomPage = null
                }
            } else if (pager.settledPage == i) {
                // Dispose the previous decoder after a swipe. Prefetch only the light poster on either side.
                androidx.compose.runtime.key(m.url) { VideoPage(vm, post, m, playing = resumed && !covered) }
            } else {
                m.preview?.let { AsyncImage(post.imageModel(it), m.alt, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
        }
        if (!showControls) return@Box // hide the controls while dragging
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.pop() }) { Icon(Ix.Close, uiText.close, tint = Color.White) }
            if (post.media.size > 1) Text("${pager.currentPage + 1} / ${post.media.size}", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Box(Modifier.weight(1f))
            // A private network's pictures open only here: a browser isn't signed in to it.
            post.media.getOrNull(pager.currentPage)?.takeUnless { hidden(it) }?.url?.takeIf { post.network != Network.Private }?.let { u ->
                IconButton(onClick = { runCatching { uri.openUri(u) } }) { Icon(Ix.Open, uiText.openOriginal, tint = Color.White) }
            }
        }
        val current = post.media.getOrNull(pager.currentPage)?.takeUnless { hidden(it) }
        val description = current?.alt?.takeIf { it.isNotBlank() }
            ?: post.text.takeIf { current?.video == false && post.cw.isNullOrBlank() && it.isNotBlank() }
        if (!zoomed && description != null) {
            val scroll = rememberScrollState()
            var clipped by remember(description) { mutableStateOf(false) }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(.45f), contentAlignment = Alignment.BottomStart) {
                Text(
                    description, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (reading) Int.MAX_VALUE else 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    onTextLayout = { if (!reading) clipped = it.hasVisualOverflow },
                    modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .72f))
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .then(if (reading) Modifier.verticalScroll(scroll) else Modifier)
                        .then(if (clipped || reading) Modifier.clickable(onClickLabel = if (reading) uiText.showLess else uiText.showMore) {
                            reading = !reading
                        } else Modifier)
                        .padding(16.dp),
                )
            }
        }

    }
}

/** ContentScale.Fit leaves gutters on one axis. Pan only where the scaled picture fills them. */
internal fun boundPan(offset: Offset, scale: Float, viewport: IntSize, aspect: Float): Offset {
    if (scale <= 1f || aspect <= 0f || !aspect.isFinite()) return Offset.Zero
    val width = viewport.width.toFloat()
    val height = viewport.height.toFloat()
    val maxX = ((min(width, height * aspect) * scale - width) / 2f).coerceAtLeast(0f)
    val maxY = ((min(height, width / aspect) * scale - height) / 2f).coerceAtLeast(0f)
    return Offset(
        if (maxX == 0f) 0f else offset.x.coerceIn(-maxX, maxX),
        if (maxY == 0f) 0f else offset.y.coerceIn(-maxY, maxY),
    )
}

/** Anchor the touched pixel while scaling. Pan is already in viewport pixels. */
internal fun pinchOffset(previous: Offset, ratio: Float, pan: Offset, centroid: Offset, size: IntSize): Offset {
    val center = Offset(size.width / 2f, size.height / 2f)
    val anchor = if (centroid == Offset.Unspecified) Offset.Zero else centroid - center
    return anchor + (previous - anchor) * ratio + pan
}

@Composable
private fun ZoomableImage(post: Post, m: Media, onZoomed: (Boolean) -> Unit) {
    val still = reduceMotion()
    val scope = rememberCoroutineScope()
    var animation by remember { mutableStateOf<Job?>(null) }
    var scale by rememberSaveable(m.url) { mutableFloatStateOf(1f) }
    var x by rememberSaveable(m.url) { mutableFloatStateOf(0f) }
    var y by rememberSaveable(m.url) { mutableFloatStateOf(0f) }
    fun offset() = Offset(x, y)
    var centroid by remember { mutableStateOf(Offset.Unspecified) }
    fun move(value: Offset) { x = value.x; y = value.y }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var aspect by remember(m.url) { mutableFloatStateOf(m.aspect ?: measuredAspect[m.url] ?: 1f) }
    fun transform(zoom: Float, position: Offset) {
        scale = zoom
        move(boundPan(position, zoom, viewport, aspect))
        onZoomed(zoom > 1f)
    }
    val state = rememberTransformableState { zoom, pan, _ ->
        animation?.cancel()
        val next = (scale * zoom).coerceIn(1f, 6f)
        // The gesture modifier is outside the layer, so pan is already in screen pixels.
        transform(next, pinchOffset(offset(), next / scale, pan, centroid, viewport))
    }
    AsyncImage(
        model = post.imageModel(m.url.ifBlank { m.thumb }),
        contentDescription = m.alt,
        contentScale = ContentScale.Fit,
        onSuccess = { result ->
            val image = result.painter.intrinsicSize
            if (image.width > 0 && image.height > 0) {
                aspect = image.width / image.height
                move(boundPan(offset(), scale, viewport, aspect))
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                viewport = it
                move(boundPan(offset(), scale, it, aspect))
            }
            .pointerInput(m.url) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        centroid = event.calculateCentroid(useCurrent = false)
                    }
                }
            }
            // Only take pan gestures while zoomed, so the pager can swipe between photos otherwise.
            .transformable(state, canPan = { scale > 1f })
            .pointerInput(still) {
                detectTapGestures(onDoubleTap = { tap ->
                    animation?.cancel()
                    val from = scale
                    val start = offset()
                    val target = if (from > 1f) 1f else 2.5f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    // Keep the tapped pixel under the finger until an image edge reaches the viewport.
                    val end = if (target == 1f) Offset.Zero else (center - tap) * (target - 1f)
                    if (still) transform(target, end) else animation = scope.launch {
                        animate(0f, 1f, animationSpec = tween(210, easing = LinearOutSlowInEasing)) { t, _ ->
                            transform(from + (target - from) * t, start + (end - start) * t)
                        }
                    }
                })
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = x
                translationY = y
            },
    )
}

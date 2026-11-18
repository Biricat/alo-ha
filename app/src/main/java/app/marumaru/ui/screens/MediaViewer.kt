package app.marumaru.ui.screens

import app.marumaru.model.Media
import app.marumaru.model.Post
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.post
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.draggable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage

/** Full-screen photos (pinch or double-tap to zoom, swipe between them) and video playback. */
@Composable
fun MediaViewer(vm: FeedViewModel, post: Post, start: Int) {
    val uri = LocalUriHandler.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (post.media.size - 1).coerceAtLeast(0))) { post.media.size }
    var zoomed by remember { mutableStateOf(false) }
    // Swipe up or down to close (as in Apple's Photos): the photo follows the finger and the black fades;
    // let go past the threshold, or flick, and it closes; otherwise it springs back.
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val dismissPx = with(androidx.compose.ui.platform.LocalDensity.current) { 140.dp.toPx() }
    val fade = (1f - kotlin.math.abs(drag.value) / (dismissPx * 4)).coerceIn(0.2f, 1f)

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade)).draggable(
            state = androidx.compose.foundation.gestures.rememberDraggableState { d -> scope.launch { drag.snapTo(drag.value + d) } },
            orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
            enabled = !zoomed,
            onDragStopped = { velocity ->
                if (kotlin.math.abs(drag.value) > dismissPx || kotlin.math.abs(velocity) > 3000f) vm.pop() else drag.animateTo(0f)
            },
        ),
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = drag.value }, userScrollEnabled = !zoomed) { i ->
            val m = post.media[i]
            if (m.video) VideoPage(vm, post, m, playing = pager.currentPage == i) else ZoomableImage(m) { zoomed = it }
        }
        if (drag.value != 0f) return@Box // hide the controls while dragging
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.pop() }) { Icon(Ix.Close.vec(), "Close", tint = Color.White) }
            if (post.media.size > 1) Text("${pager.currentPage + 1} / ${post.media.size}", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Box(Modifier.weight(1f))
            post.media.getOrNull(pager.currentPage)?.url?.let { u ->
                IconButton(onClick = { runCatching { uri.openUri(u) } }) { Icon(Ix.Open.vec(), "Open original", tint = Color.White) }
            }
        }
        post.media.getOrNull(pager.currentPage)?.alt?.takeIf { it.isNotBlank() }?.let { alt ->
            Text(
                alt,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 6,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f))
                    .windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
            )
        }
    }
}

@Composable
private fun ZoomableImage(m: Media, onZoomed: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan * scale
        onZoomed(scale > 1f)
    }
    AsyncImage(
        model = m.url.ifBlank { m.thumb },
        contentDescription = m.alt,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            // Only take pan gestures while zoomed, so the pager can swipe between photos otherwise.
            .transformable(state, canPan = { scale > 1f })
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                    onZoomed(scale > 1f)
                })
            }
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
    )
}

@Composable
private fun VideoPage(vm: FeedViewModel, post: Post, m: Media, playing: Boolean) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(m.url) { url = runCatching { vm.playableUrl(post, m) } }
    val player = remember { ExoPlayer.Builder(ctx).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(url) {
        url?.getOrNull()?.let {
            player.setMediaItem(MediaItem.fromUri(it))
            player.prepare()
        }
    }
    LaunchedEffect(playing, url) { player.playWhenReady = playing && url?.isSuccess == true }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            url == null -> CircularProgressIndicator()
            url!!.isFailure -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(url!!.exceptionOrNull()?.friendly ?: "Couldn't play this video.", color = Color.White)
            }
            else -> AndroidView(
                factory = { PlayerView(it).apply { this.player = player; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

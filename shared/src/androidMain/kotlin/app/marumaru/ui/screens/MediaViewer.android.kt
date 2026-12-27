package app.marumaru.ui.screens

import app.marumaru.model.Media
import app.marumaru.model.Post
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.post
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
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

@Composable
internal actual fun VideoPage(vm: FeedViewModel, post: Post, m: Media, playing: Boolean) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf<Result<String>?>(null) }
    val quality = currentVideoQuality(vm, m.aspect)
    LaunchedEffect(m.url) {
        url = runCatching { vm.playableUrl(post, m, quality.shortSide) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
    val player = remember { ExoPlayer.Builder(ctx).build() }
    LaunchedEffect(player, quality, m.aspect) { player.limitQuality(quality, (m.aspect ?: 1f) < 1f) }
    DisposableEffect(player) {
        onDispose {
            vm.saveVideoPosition(m.url, player.currentPosition, player.duration)
            player.release()
        }
    }
    LaunchedEffect(url) {
        url?.getOrNull()?.let {
            player.setMediaItem(MediaItem.fromUri(it), vm.videoPosition(m.url))
            player.prepare()
        }
    }
    // If the user paused in the native controls, returning to the gallery must preserve that pause.
    var resumePlayback by remember(player) { mutableStateOf(true) }
    if (playing && url?.isSuccess == true) DisposableEffect(player) {
        player.playWhenReady = resumePlayback
        onDispose {
            resumePlayback = player.playWhenReady
            player.pause()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            url == null -> CircularProgressIndicator()
            url!!.isFailure -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(url!!.exceptionOrNull()?.friendly ?: "Couldn't play this video.", color = Color.White)
            }
            else -> AndroidView(
                factory = { PlayerView(it).apply { this.player = player; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) } },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

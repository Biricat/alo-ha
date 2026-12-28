package app.marumaru.ui.screens

import app.marumaru.platform.AppContext
import app.marumaru.shared.R

import app.marumaru.ui.platform.durationLabel
import app.marumaru.model.Media
import app.marumaru.model.Post
import app.marumaru.net.float
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.ratio
import app.marumaru.text.inline
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/** One callback for the process. Assume metered until we hear about the active default network. */
private object Metered : ConnectivityManager.NetworkCallback() {
    var online by mutableStateOf(false)
        private set
    var now by mutableStateOf(true)
        private set

    init {
        AppContext.context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(this)
    }

    override fun onAvailable(network: android.net.Network) { now = true }
    override fun onCapabilitiesChanged(network: android.net.Network, capabilities: NetworkCapabilities) {
        online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        now = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
    override fun onLost(network: android.net.Network) { online = false; now = true }
}

internal actual fun meteredConnection() = Metered.now
internal actual fun onlineConnection() = Metered.online
internal actual fun constrainedConnection() = false

/** Whether videos may play on their own right now: the setting, the connection, and Android's "remove animations". */
actual fun autoplayAllowed(mode: AutoplayMode): Boolean {
    val ctx = AppContext.context
    if (mode == AutoplayMode.Never) return false
    if (Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return false
    return mode == AutoplayMode.Always || !meteredConnection()
}

/** Adjust the existing player so changing networks never seeks or unpauses the video. */
internal fun ExoPlayer.limitQuality(quality: VideoQuality, vertical: Boolean) {
    val short = quality.shortSide
    val long = quality.longSide
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setMaxVideoSize(if (vertical) short else long, if (vertical) long else short)
        .setMaxVideoBitrate(quality.peakBitrate)
        .build()
}

/** An ExoPlayer for [m], following the app-wide mute setting, resuming where you left off and remembering where you stop. */
@Composable
fun rememberVideoPlayer(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, active: Boolean = true): Triple<ExoPlayer, String?, String?> {
    val ctx = LocalContext.current
    var url by remember(m.url) { mutableStateOf<String?>(null) }
    // Why it can't play (the address couldn't be found, or the player gave up), instead of a spinner forever.
    var failed by remember(m.url) { mutableStateOf<String?>(null) }
    val quality = currentVideoQuality(vm, m.aspect)
    LaunchedEffect(m.url) { url = runCatching { vm.playableUrl(p, m, quality.shortSide) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed = "Couldn't play this video. ${it.friendly}" }.getOrNull() }
    val player = remember(m.url, loop) {
        // Repeat mode can prefetch many copies of a short clip before its first frame.
        // Keep a short rewind window on this player and only replay at the actual end.
        val builder = ExoPlayer.Builder(ctx)
        if (loop) builder.setLoadControl(DefaultLoadControl.Builder().setBackBuffer(5_000, false).build())
        builder.build().apply {
            volume = if (vm.videoMuted) 0f else 1f
        }
    }
    LaunchedEffect(player, quality, m.aspect) { player.limitQuality(quality, (m.aspect ?: 1f) < 1f) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (loop && state == Player.STATE_ENDED && player.duration > 0) {
                    // Seeking leaves playWhenReady alone, including a pause or lost focus at the boundary.
                    player.seekTo(0)
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                failed = "Couldn't play this video (${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')})."
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, vm.videoMuted) {
        player.volume = if (vm.videoMuted) 0f else 1f
        player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, !vm.videoMuted)
    }
    LaunchedEffect(player, url) {
        url?.let {
            player.setMediaItem(MediaItem.fromUri(it), vm.videoPosition(p.videoProgressKey(m)))
            player.prepare()
        }
    }
    controlVideo(vm, player, p.videoProgressKey(m), active && url != null && failed == null)
    return Triple(player, url, failed)
}

@Composable
internal fun controlVideo(vm: FeedViewModel, player: ExoPlayer, progressKey: String, active: Boolean) {
    playbackSession(vm.playbackFocus, player, active,
        start = { resume -> player.playWhenReady = resume },
        stop = {
            val playing = player.playWhenReady
            player.pause()
            vm.saveVideoPosition(progressKey, player.currentPosition, player.duration)
            playing
        },
    )
}

@Composable
internal actual fun PlayingVideo(vm: FeedViewModel, p: Post, m: Media, modifier: Modifier, onOpen: () -> Unit) {
    val (player, url) = rememberVideoPlayer(vm, p, m, loop = true)
    if (url == null) return
    var left by remember { mutableStateOf<Long?>(null) }
    var firstFrame by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onRenderedFirstFrame() { firstFrame = true } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(player) {
        while (true) {
            left = player.duration.takeIf { it > 0 }?.let { (it - player.currentPosition).coerceAtLeast(0) / 1000 }
            kotlinx.coroutines.delay(500)
        }
    }
    Box(modifier) {
        AndroidView(
            factory = { c ->
                // TextureView-backed (see layout): scrolls with the list without flashing black.
                (android.view.LayoutInflater.from(c).inflate(R.layout.inline_player, null) as PlayerView).apply { this.player = player }
            },
            modifier = Modifier.matchParentSize(),
        )
        // The thumbnail stays on top until the first frame is actually drawn.
        if (!firstFrame) coil3.compose.AsyncImage(m.preview, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Watch", onClick = onOpen))
        left?.let { s ->
            androidx.compose.material3.Text(
                durationLabel(s),
                color = androidx.compose.ui.graphics.Color.White,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(8.dp)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        MuteButton(vm, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(6.dp))
    }
}

actual object Pip {
    /** The open video's shape while the watch page is showing; null when there's nothing to float. */
    actual var aspect: Float? = null
    actual var active by mutableStateOf(false)
    var activity: java.lang.ref.WeakReference<android.app.Activity>? = null

    actual fun supported() = AppContext.context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Floats the watch page's video; true when it did. */
    actual fun enter(): Boolean {
        val a = activity?.get() ?: return false
        val ratio = aspect ?: return false
        return runCatching {
            a.enterPictureInPictureMode(
                android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational((ratio * 1000).toInt(), 1000)).build(),
            )
        }.getOrDefault(false)
    }
}

actual class WatchVideo(val player: ExoPlayer, actual val url: String?, actual val failed: String?) {
    // Compared by value like the Triple it replaces, so effects keyed on it restart only when something changed.
    override fun equals(other: Any?) = other is WatchVideo && other.player === player && other.url == url && other.failed == failed
    override fun hashCode() = (player.hashCode() * 31 + url.hashCode()) * 31 + failed.hashCode()
}

@Composable
actual fun rememberWatchVideo(vm: FeedViewModel, p: Post, m: Media, active: Boolean): WatchVideo =
    rememberVideoPlayer(vm, p, m, loop = false, active = active).let { (player, url, failed) -> WatchVideo(player, url, failed) }

@Composable
actual fun WatchVideoSurface(v: WatchVideo, modifier: Modifier, controls: Boolean) =
    if (controls) AndroidView(factory = { PlayerView(it).apply { this.player = v.player; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) } }, modifier = modifier)
    else AndroidView(factory = { PlayerView(it).apply { player = v.player; useController = false } }, modifier = modifier)

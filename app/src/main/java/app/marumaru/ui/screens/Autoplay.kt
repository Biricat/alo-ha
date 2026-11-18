package app.marumaru.ui.screens

import app.marumaru.R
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
import app.marumaru.ui.theme.vec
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

enum class AutoplayMode(val label: String) { Always("Always"), Wifi("On Wi-Fi only"), Never("Never") }

/** Which inline video is the one to play: the most visible, once at least 60% of it is on screen. */
class AutoplayFocus {
    val visible = mutableStateMapOf<String, Float>()
    val active by derivedStateOf { visible.entries.filter { it.value >= 0.6f }.maxByOrNull { it.value }?.key }
}

/** True under a screen pushed over the tabs, where nothing should play. */
val LocalCovered = compositionLocalOf { false }

/** Provided by lists of posts; without one, videos only show their thumbnail. */
val LocalAutoplay = compositionLocalOf<AutoplayFocus?> { null }

/** Whether videos may play on their own right now: the setting, the connection, and Android's "remove animations". */
fun autoplayAllowed(ctx: Context, mode: AutoplayMode): Boolean {
    if (mode == AutoplayMode.Never) return false
    if (Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return false
    if (mode == AutoplayMode.Always) return true
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
}

/**
 * A video in a feed: its thumbnail, and when it's the most visible video on screen, the video itself playing
 * muted and looping in place. Tapping opens the full player with sound.
 */
@Composable
fun InlineVideo(p: Post, m: Media, modifier: Modifier) {
    val env = LocalPostEnv.current
    val focus = LocalAutoplay.current
    val ctx = LocalContext.current
    val key = p.id + "|" + m.url
    val vm = env.vm
    val covered = m.sensitive && env.display.blurSensitive && "media:${p.id}" !in env.revealed
    // Not while another screen is on top, nor while the app is in the background.
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val play = vm != null && focus != null && !covered && !LocalCovered.current && resumed && focus.active == key && autoplayAllowed(ctx, vm.autoplay)
    if (focus != null) DisposableEffect(key) { onDispose { focus.visible.remove(key) } }
    // Clipped: in "zoom" mode the player enlarges its picture to crop it, and unclipped that spills past the thumbnail.
    Box(
        modifier.clipToBounds().onGloballyPositioned { c ->
            if (focus != null && c.size.height > 0) focus.visible[key] = (c.boundsInWindow().height / c.size.height).coerceIn(0f, 1f)
        },
    ) {
        // The thumbnail sets the size; the playing video only fills it, so starting playback never changes the layout.
        MediaImage(p, m, Modifier.fillMaxSize())
        if (play) PlayingVideo(vm!!, p, m, Modifier.matchParentSize()) { env.openMedia(p, p.media.indexOf(m).coerceAtLeast(0)) }
    }
}

/** An ExoPlayer for [m], following the app-wide mute setting, resuming where you left off and remembering where you stop. */
@Composable
fun rememberVideoPlayer(vm: FeedViewModel, p: Post, m: Media, loop: Boolean): Triple<ExoPlayer, String?, String?> {
    val ctx = LocalContext.current
    var url by remember(m.url) { mutableStateOf<String?>(null) }
    // Why it can't play (the address couldn't be found, or the player gave up), instead of a spinner forever.
    var failed by remember(m.url) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.url) { url = runCatching { vm.playableUrl(p, m) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed = "Couldn't play this video. ${it.friendly}" }.getOrNull() }
    val player = remember { ExoPlayer.Builder(ctx).build().apply { if (loop) repeatMode = Player.REPEAT_MODE_ONE } }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failed = "Couldn't play this video (${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')})." } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    DisposableEffect(Unit) {
        onDispose {
            vm.saveVideoPosition(m.url, player.currentPosition, player.duration)
            player.release()
        }
    }
    LaunchedEffect(vm.videoMuted) { player.volume = if (vm.videoMuted) 0f else 1f }
    LaunchedEffect(url) {
        url?.let {
            player.setMediaItem(MediaItem.fromUri(it), vm.videoPosition(m.url))
            player.prepare()
            player.playWhenReady = true
        }
    }
    return Triple(player, url, failed)
}

@Composable
private fun PlayingVideo(vm: FeedViewModel, p: Post, m: Media, modifier: Modifier, onOpen: () -> Unit) {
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
        if (!firstFrame) coil3.compose.AsyncImage(m.thumb ?: m.url, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Watch", onClick = onOpen))
        left?.let { s ->
            androidx.compose.material3.Text(
                "%d:%02d".format(s / 60, s % 60),
                color = androidx.compose.ui.graphics.Color.White,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(8.dp)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        MuteButton(vm, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(6.dp))
    }
}

/** One switch for every video in the app: unmute here and the next video plays with sound too. */
@Composable
fun MuteButton(vm: FeedViewModel, modifier: Modifier = Modifier) {
    Box(
        modifier.size(34.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f))
            .clickable(onClickLabel = if (vm.videoMuted) "Turn sound on" else "Mute") { vm.toggleVideoMuted() },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            (if (vm.videoMuted) Ix.VolumeSlash else Ix.Volume).vec(),
            if (vm.videoMuted) "Sound off" else "Sound on",
            Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White,
        )
    }
}

/** Picture in picture for the watch page: it says when a video can float, the activity enters and reports back. */
object Pip {
    /** The open video's shape while the watch page is showing; null when there's nothing to float. */
    var aspect: Float? = null
    var active by mutableStateOf(false)
    var activity: java.lang.ref.WeakReference<android.app.Activity>? = null

    fun supported(ctx: Context) = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Floats the watch page's video; true when it did. */
    fun enter(): Boolean {
        val a = activity?.get() ?: return false
        val ratio = aspect ?: return false
        return runCatching {
            a.enterPictureInPictureMode(
                android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational((ratio * 1000).toInt(), 1000)).build(),
            )
        }.getOrDefault(false)
    }
}

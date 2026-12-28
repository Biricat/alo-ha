@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.marumaru.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import app.marumaru.model.Media
import app.marumaru.model.Post
import app.marumaru.net.friendly
import app.marumaru.ui.platform.durationLabel
import app.marumaru.ui.state.FeedViewModel
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.setPreferredPeakBitRate
import platform.AVFoundation.setPreferredMaximumResolution
import platform.CoreGraphics.CGSizeMake
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.setMuted
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

/** An AVPlayer for [m] with what the screens show around it (from the next branch's iOS player). */
private class AvVideo(val player: AVPlayer) {
    var url by mutableStateOf<String?>(null)
    var failed by mutableStateOf<String?>(null)
    var firstFrame by mutableStateOf(false)
    val positionMs: Long get() = (CMTimeGetSeconds(player.currentTime()) * 1000).toLong().coerceAtLeast(0)
    val durationMs: Long get() = player.currentItem?.duration?.let { (CMTimeGetSeconds(it) * 1000).toLong() }?.takeIf { it > 0 } ?: 0L
}

/** Follows the app-wide mute setting, resumes where you left off and remembers where you stop, as on Android. */
@Composable
private fun rememberAvVideo(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, active: Boolean = true): AvVideo {
    val v = remember(m.url) { AvVideo(AVPlayer()) }
    val player = v.player
    val quality = currentVideoQuality(vm, m.aspect)
    // Update the current item in place. Do not reset a paused player or lose its position.
    LaunchedEffect(v.url, quality, m.aspect) {
        val item = player.currentItem ?: return@LaunchedEffect
        val short = quality.shortSide.toDouble()
        val long = quality.longSide.toDouble()
        item.setPreferredPeakBitRate(quality.peakBitrate.toDouble())
        item.setPreferredMaximumResolution(if ((m.aspect ?: 1f) < 1f) CGSizeMake(short, long) else CGSizeMake(long, short))
    }
    LaunchedEffect(m.url) {
        val url = runCatching { vm.playableUrl(p, m, quality.shortSide) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; v.failed = "Couldn't play this video. ${it.friendly}" }.getOrNull()
            ?: return@LaunchedEffect
        val item = NSURL.URLWithString(url)?.let { AVPlayerItem(uRL = it) } ?: return@LaunchedEffect run { v.failed = "Couldn't play this video." }
        item.setPreferredPeakBitRate(quality.peakBitrate.toDouble())
        player.replaceCurrentItemWithPlayerItem(item)
        vm.videoPosition(p.videoProgressKey(m)).takeIf { it > 0 }?.let { player.seekToTime(CMTimeMakeWithSeconds(it / 1000.0, 600)) }
        v.url = url
        // shortcut: the first frame is taken as drawn 300 ms after starting; observe readyForDisplay if stills flicker.
        kotlinx.coroutines.delay(300)
        v.firstFrame = true
        while (true) {
            if (player.currentItem?.status == AVPlayerItemStatusFailed) { v.failed = "Couldn't play this video."; break }
            kotlinx.coroutines.delay(1_000)
        }
    }
    LaunchedEffect(player, vm.videoMuted) { player.setMuted(vm.videoMuted) }
    DisposableEffect(player) {
        onDispose {
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }
    val session = playbackSession(vm.playbackFocus, player, active && v.url != null && v.failed == null,
        start = { resume -> if (resume) player.play() },
        stop = {
            val playing = player.rate > 0f
            player.pause()
            vm.saveVideoPosition(p.videoProgressKey(m), v.positionMs, v.durationMs)
            playing
        },
    )
    DisposableEffect(player) {
        val o = if (loop) NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, null, NSOperationQueue.mainQueue) { n ->
            if (session.active && n?.`object` == player.currentItem) { player.seekToTime(CMTimeMakeWithSeconds(0.0, 600)); player.play() }
        } else null
        onDispose {
            o?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        }
    }
    return v
}

/** A view whose layer is the player's, kept the size of the view. */
private class PlayerLayerView(val playerLayer: AVPlayerLayer) : UIView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(playerLayer) }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin(); CATransaction.setDisableActions(true)
        playerLayer.frame = bounds
        CATransaction.commit()
    }
}

@Composable
private fun FillingVideo(v: AvVideo, modifier: Modifier) = UIKitView(
    factory = { PlayerLayerView(AVPlayerLayer.playerLayerWithPlayer(v.player).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }) },
    modifier = modifier,
    onRelease = { it.playerLayer.player = null },
)

/** Whether the current connection costs money (cellular, a hotspot), kept up to date by the system. */
private object Metered {
    // Wait for the first path before allowing Wi-Fi-only playback. Path updates arrive on the main queue.
    var online by mutableStateOf(false)
        private set
    var now by mutableStateOf(true)
        private set
    var constrained by mutableStateOf(false)
        private set
    init {
        val monitor = platform.Network.nw_path_monitor_create()
        platform.Network.nw_path_monitor_set_update_handler(monitor) { path ->
            constrained = platform.Network.nw_path_is_constrained(path)
            now = platform.Network.nw_path_is_expensive(path) || constrained
            online = platform.Network.nw_path_get_status(path) == platform.Network.nw_path_status_satisfied
        }
        platform.Network.nw_path_monitor_set_queue(monitor, platform.darwin.dispatch_get_main_queue())
        platform.Network.nw_path_monitor_start(monitor)
    }
}

internal actual fun meteredConnection() = Metered.now
internal actual fun onlineConnection() = Metered.online
internal actual fun constrainedConnection() = Metered.constrained

actual fun autoplayAllowed(mode: AutoplayMode): Boolean {
    if (mode == AutoplayMode.Never) return false
    // Reduce Motion turns autoplay off, as Android's "remove animations" does.
    if (platform.UIKit.UIAccessibilityIsReduceMotionEnabled()) return false
    return mode == AutoplayMode.Always || !Metered.now
}

@Composable
internal actual fun PlayingVideo(vm: FeedViewModel, p: Post, m: Media, modifier: Modifier, onOpen: () -> Unit) {
    val v = rememberAvVideo(vm, p, m, loop = true)
    if (v.url == null) return
    var left by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(v) {
        while (true) {
            left = v.durationMs.takeIf { it > 0 }?.let { (it - v.positionMs).coerceAtLeast(0) / 1000 }
            kotlinx.coroutines.delay(500)
        }
    }
    Box(modifier) {
        FillingVideo(v, Modifier.matchParentSize())
        // The thumbnail stays on top until the first frame is drawn.
        if (!v.firstFrame) coil3.compose.AsyncImage(m.preview, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Watch", onClick = onOpen))
        left?.let { s ->
            Text(
                durationLabel(s), color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        MuteButton(vm, Modifier.align(Alignment.BottomEnd).padding(6.dp))
    }
}

@Composable
internal actual fun ShortVideo(vm: FeedViewModel, p: Post, m: Media, paused: Boolean) {
    val v = rememberAvVideo(vm, p, m, loop = true, active = !paused)
    Box(Modifier.fillMaxSize()) {
        if (v.url != null) FillingVideo(v, Modifier.fillMaxSize())
        if (!v.firstFrame) coil3.compose.AsyncImage(m.preview, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        v.failed?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center).padding(32.dp)) }
    }
}

actual class WatchVideo internal constructor(internal val v: Any) {
    private val av get() = v as AvVideo
    actual val url: String? get() = av.url
    actual val failed: String? get() = av.failed
}

@Composable
actual fun rememberWatchVideo(vm: FeedViewModel, p: Post, m: Media, active: Boolean): WatchVideo {
    val v = rememberAvVideo(vm, p, m, loop = false, active = active)
    return remember(v) { WatchVideo(v) }
}

@Composable
actual fun WatchVideoSurface(v: WatchVideo, modifier: Modifier, controls: Boolean) {
    val av = v.v as AvVideo
    val player = av.player
    if (controls) {
        // The system's own player, with its play bar, AirPlay and picture in picture.
        val controller = remember(player) { platform.AVKit.AVPlayerViewController().apply { this.player = player } }
        UIKitView(factory = { controller.view }, modifier = modifier, onRelease = { controller.player = null })
    } else FillingVideo(av, modifier)
}

actual object Pip {
    actual var aspect: Float? = null
    actual var active: Boolean = false
    // AVKit's own player offers picture in picture from its controls.
    actual fun supported() = false
    actual fun enter() = false
}

@Composable
internal actual fun VideoPage(vm: FeedViewModel, post: Post, m: Media, playing: Boolean) {
    val v = rememberAvVideo(vm, post, m, loop = false, active = playing)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            v.failed != null -> Text(v.failed!!, color = Color.White)
            v.url == null -> androidx.compose.material3.CircularProgressIndicator()
            else -> {
                val controller = remember(v.player) { platform.AVKit.AVPlayerViewController().apply { this.player = v.player } }
                UIKitView(factory = { controller.view }, modifier = Modifier.fillMaxSize(), onRelease = { controller.player = null })
            }
        }
    }
}

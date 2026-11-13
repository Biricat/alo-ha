package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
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
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.setMuted
import platform.AVKit.AVPlayerViewController
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

@OptIn(ExperimentalForeignApi::class)
private class AvPlayback(val player: AVPlayer) : VideoPlayback {
    override var ready by mutableStateOf(false)
    override var failed by mutableStateOf<String?>(null)
    override var firstFrame by mutableStateOf(false)
    override val positionMs: Long get() = (CMTimeGetSeconds(player.currentTime()) * 1000).toLong().coerceAtLeast(0)
    override val durationMs: Long get() = player.currentItem?.duration?.let { (CMTimeGetSeconds(it) * 1000).toLong() }?.takeIf { it > 0 } ?: 0L
    override fun play(on: Boolean) { if (on) player.play() else player.pause() }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberVideoPlayback(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, followMute: Boolean, resume: Boolean): VideoPlayback {
    val v = remember(m.url) { AvPlayback(AVPlayer()) }
    val player = v.player
    LaunchedEffect(m.url) {
        val url = runCatching { vm.playableUrl(p, m) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; v.failed = "Couldn't play this video. ${it.friendly}" }.getOrNull()
            ?: return@LaunchedEffect
        val item = NSURL.URLWithString(url)?.let { AVPlayerItem(uRL = it) } ?: return@LaunchedEffect run { v.failed = "Couldn't play this video." }
        player.replaceCurrentItemWithPlayerItem(item)
        if (resume) vm.videoPosition(m.url).takeIf { it > 0 }?.let { player.seekToTime(CMTimeMakeWithSeconds(it / 1000.0, 600)) }
        player.play()
        v.ready = true
        // The first frame is drawn as soon as the item starts; a short wait keeps the still up until then.
        kotlinx.coroutines.delay(300)
        v.firstFrame = true
        while (true) {
            if (player.currentItem?.status == AVPlayerItemStatusFailed) { v.failed = "Couldn't play this video."; break }
            kotlinx.coroutines.delay(1_000)
        }
    }
    if (followMute) LaunchedEffect(vm.videoMuted) { player.setMuted(vm.videoMuted) }
    DisposableEffect(player) {
        // Looping: back to the start at the end.
        val o = if (loop) NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, null, NSOperationQueue.mainQueue) { n ->
            if (n?.`object` == player.currentItem) { player.seekToTime(CMTimeMakeWithSeconds(0.0, 600)); player.play() }
        } else null
        onDispose {
            o?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
            if (resume) vm.saveVideoPosition(m.url, v.positionMs, v.durationMs)
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }
    return v
}

/** A view whose layer is the player's, kept the size of the view. */
@OptIn(ExperimentalForeignApi::class)
private class PlayerLayerView(val layerOfPlayer: AVPlayerLayer) : UIView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(layerOfPlayer) }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin(); CATransaction.setDisableActions(true)
        layerOfPlayer.frame = bounds
        CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun VideoSurface(v: VideoPlayback, modifier: Modifier, controls: Boolean, fill: Boolean) {
    val player = (v as? AvPlayback)?.player ?: return
    if (controls) {
        // The system's own player, with its play bar, AirPlay and picture in picture.
        val controller = remember(player) { AVPlayerViewController().apply { this.player = player } }
        UIKitView(factory = { controller.view }, modifier = modifier)
    } else {
        UIKitView(
            factory = { PlayerLayerView(AVPlayerLayer.playerLayerWithPlayer(player).apply { videoGravity = if (fill) AVLayerVideoGravityResizeAspectFill else AVLayerVideoGravityResizeAspect }) },
            modifier = modifier,
        )
    }
}

/** Whether the current connection costs money (cellular, a hotspot), kept up to date by the system. */
private object Metered {
    @kotlin.concurrent.Volatile var now = false
    init {
        val monitor = platform.Network.nw_path_monitor_create()
        platform.Network.nw_path_monitor_set_update_handler(monitor) { path -> now = platform.Network.nw_path_is_expensive(path) }
        platform.Network.nw_path_monitor_set_queue(monitor, platform.darwin.dispatch_get_main_queue())
        platform.Network.nw_path_monitor_start(monitor)
    }
}

actual fun autoplayAllowed(mode: AutoplayMode): Boolean {
    if (mode == AutoplayMode.Never) return false
    // Reduce Motion turns autoplay off, as Android's "remove animations" does.
    if (platform.UIKit.UIAccessibilityIsReduceMotionEnabled()) return false
    return mode == AutoplayMode.Always || !Metered.now
}

actual object Pip {
    actual var aspect: Float? = null
    actual val active: Boolean = false
    // AVKit's own player offers picture in picture from its controls.
    actual fun supported() = false
    actual fun enter() = false
}

actual fun shareText(text: String) {
    val vc = platform.UIKit.UIActivityViewController(listOf(text), null)
    platform.UIKit.UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(vc, true, null)
}

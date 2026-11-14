package app.marumaru

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

private class ExoPlayback(val player: ExoPlayer) : VideoPlayback {
    override var ready by mutableStateOf(false)
    override var failed by mutableStateOf<String?>(null)
    override var firstFrame by mutableStateOf(false)
    override val positionMs get() = player.currentPosition
    override val durationMs get() = player.duration
    override fun play(on: Boolean) { player.playWhenReady = on }
}

/**
 * Players kept for the next video. Building a player and releasing one each blocks the main thread for tens of
 * milliseconds, which was a stutter every time a video scrolled past or Shorts moved on.
 */
private object Players {
    private val idle = ArrayDeque<ExoPlayer>()
    private const val KEEP = 2

    fun take(ctx: Context): ExoPlayer = idle.removeFirstOrNull() ?: ExoPlayer.Builder(ctx.applicationContext)
        // Seconds ahead, not the default fifty: a feed video rarely plays that long, and the buffer is memory.
        .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(2_500, 15_000, 1_000, 2_000).build())
        .build()

    fun give(p: ExoPlayer) {
        p.playWhenReady = false
        p.stop()
        p.clearMediaItems()
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.volume = 1f
        if (idle.size < KEEP) idle.addLast(p) else p.release()
    }
}

@Composable
actual fun rememberVideoPlayback(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, followMute: Boolean, resume: Boolean): VideoPlayback {
    val ctx = LocalContext.current
    val v = remember(m.url) { ExoPlayback(Players.take(ctx).apply { if (loop) repeatMode = Player.REPEAT_MODE_ONE }) }
    val player = v.player
    var url by remember(m.url) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.url) {
        url = runCatching { vm.playableUrl(p, m) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; v.failed = "Couldn't play this video. ${it.friendly}" }.getOrNull()
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                v.failed = "Couldn't play this video (${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')})."
            }
            override fun onRenderedFirstFrame() { v.firstFrame = true }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            if (resume) vm.saveVideoPosition(m.url, player.currentPosition, player.duration)
            Players.give(player)
        }
    }
    if (followMute) LaunchedEffect(vm.videoMuted) { player.volume = if (vm.videoMuted) 0f else 1f }
    LaunchedEffect(url) {
        url?.let {
            player.setMediaItem(MediaItem.fromUri(it), if (resume) vm.videoPosition(m.url) else 0L)
            player.prepare()
            player.playWhenReady = true
            v.ready = true
        }
    }
    return v
}

@Composable
actual fun VideoSurface(v: VideoPlayback, modifier: Modifier, controls: Boolean, fill: Boolean) {
    val player = (v as ExoPlayback).player
    AndroidView(
        factory = { c ->
            if (fill) (android.view.LayoutInflater.from(c).inflate(app.marumaru.shared.R.layout.inline_player, null) as PlayerView).apply { this.player = player }
            else PlayerView(c).apply { this.player = player; useController = controls; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) }
        },
        modifier = modifier,
        // The player goes back to the pool for the next video: this view lets go of it.
        onRelease = { it.player = null },
    )
}

actual fun autoplayAllowed(mode: AutoplayMode): Boolean {
    if (mode == AutoplayMode.Never) return false
    val ctx = AppContext.context
    if (Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return false
    if (mode == AutoplayMode.Always) return true
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
}

actual object Pip {
    actual var aspect: Float? = null
    private var floating by mutableStateOf(false)
    actual val active: Boolean get() = floating
    /** Set by MainActivity when the floating window opens or closes. */
    fun setActive(on: Boolean) { floating = on }
    /** The activity that floats; set by MainActivity. */
    var activity: java.lang.ref.WeakReference<android.app.Activity>? = null

    actual fun supported() = AppContext.context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    actual fun enter(): Boolean {
        val a = activity?.get() ?: return false
        val ratio = aspect ?: return false
        return runCatching {
            a.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational((ratio * 1000).toInt(), 1000)).build())
        }.getOrDefault(false)
    }
}

actual fun shareText(text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    runCatching { AppContext.context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

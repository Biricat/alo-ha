package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

// shortcut: no video player here yet (AVPlayer on iOS and a desktop player come later); the still shows instead.
private object NoPlayback : VideoPlayback {
    override val ready = false
    override val failed: String? = null
    override val firstFrame = false
    override val positionMs = 0L
    override val durationMs = 0L
    override fun play(on: Boolean) {}
}

@Composable
actual fun rememberVideoPlayback(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, followMute: Boolean, resume: Boolean): VideoPlayback = remember { NoPlayback }

@Composable
actual fun VideoSurface(v: VideoPlayback, modifier: Modifier, controls: Boolean, fill: Boolean) {}

actual fun autoplayAllowed(mode: AutoplayMode): Boolean = false

actual object Pip {
    actual var aspect: Float? = null
    actual val active: Boolean = false
    actual fun supported() = false
    actual fun enter() = false
}

/** Desktop has no share sheet: the link goes to the clipboard. */
actual fun shareText(text: String) {
    runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null) }
}

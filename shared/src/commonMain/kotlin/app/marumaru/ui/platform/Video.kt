package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A video playing in the app; each platform's player implements it (ExoPlayer on Android). */
interface VideoPlayback {
    /** The playable address was found and given to the player. */
    val ready: Boolean
    /** Why it can't play, in words, instead of a spinner forever. */
    val failed: String?
    /** The first frame is on screen (until then the still stays on top, so nothing flashes). */
    val firstFrame: Boolean
    val positionMs: Long
    val durationMs: Long
    fun play(on: Boolean)
}

/**
 * A player for [m]. With [followMute] it follows the app-wide mute switch, and with [resume] it starts where you left
 * off and remembers where you stop.
 */
@Composable
expect fun rememberVideoPlayback(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, followMute: Boolean = true, resume: Boolean = true): VideoPlayback

/** The picture. [controls]: the platform's play bar; [fill]: cropped to fill (feeds, Shorts), drawn so it scrolls without flashing. */
@Composable
expect fun VideoSurface(v: VideoPlayback, modifier: Modifier, controls: Boolean, fill: Boolean = false)

/** Whether videos may play on their own right now: the setting, the connection, and the system's reduce-motion. */
expect fun autoplayAllowed(mode: AutoplayMode): Boolean

/** Picture in picture: the watch page's video floats when you leave the app (Android). */
expect object Pip {
    /** The open video's shape while the watch page is showing; null when there's nothing to float. */
    var aspect: Float?
    /** The app is showing only the floating video. */
    val active: Boolean
    fun supported(): Boolean
    /** Floats the watch page's video; true when it did. */
    fun enter(): Boolean
}

/** The system share sheet for [text] (a link). */
expect fun shareText(text: String)

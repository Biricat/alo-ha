package app.marumaru.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.platform.sha256
import app.marumaru.ui.state.FeedViewModel

/** A private video's signed link expires and must never become a saved playback key. */
internal fun Post.videoProgressKey(item: Media): String {
    if (network != Network.Private) return item.url
    val identity = "$via\n$id\n${media.indexOf(item)}"
    return "private:" + sha256(identity.encodeToByteArray()).toHexString()
}

/** The watch page's player (ExoPlayer on Android, AVPlayer on iOS): its address once found, or why it can't play. */
expect class WatchVideo {
    val url: String?
    val failed: String?
}

/** A player for [m] that doesn't loop, following the mute setting and resuming where you left off. */
@Composable
expect fun rememberWatchVideo(vm: FeedViewModel, p: Post, m: Media, active: Boolean): WatchVideo

/** The video's picture; [controls] adds the play bar. */
@Composable
expect fun WatchVideoSurface(v: WatchVideo, modifier: Modifier, controls: Boolean)

/** Picture in picture for the watch page: it says when a video can float, the platform enters and reports back. */
expect object Pip {
    /** The open video's shape while the watch page is showing; null when there's nothing to float. */
    var aspect: Float?
    var active: Boolean
    fun supported(): Boolean
    /** Floats the watch page's video; true when it did. */
    fun enter(): Boolean
}

/** One full-screen video in the media viewer, playing while [playing]. */
@Composable
internal expect fun VideoPage(vm: FeedViewModel, post: Post, m: Media, playing: Boolean)

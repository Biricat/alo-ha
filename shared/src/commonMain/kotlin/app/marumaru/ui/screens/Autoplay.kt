package app.marumaru.ui.screens

import app.marumaru.config.Has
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
import androidx.lifecycle.compose.currentStateAsState


/** Which inline video is the one to play: the most visible, once at least 60% of it is on screen. */
class AutoplayFocus {
    val visible = mutableStateMapOf<String, Float>()
    val active by derivedStateOf { visible.entries.filter { it.value >= 0.6f }.maxByOrNull { it.value }?.key }
}

/** True under a screen pushed over the tabs, where nothing should play. */
val LocalCovered = compositionLocalOf { false }

/** Provided by lists of posts; without one, videos only show their thumbnail. */
val LocalAutoplay = compositionLocalOf<AutoplayFocus?> { null }

/** Whether videos may play on their own right now: the setting, the connection, and the system's "remove animations". */
expect fun autoplayAllowed(mode: AutoplayMode): Boolean

/** Updated by the OS when the connection changes, including while the feed stays on screen. */
internal expect fun meteredConnection(): Boolean
internal expect fun onlineConnection(): Boolean
internal expect fun constrainedConnection(): Boolean

/** System Low Data Mode applies even when the app's metered-only preference is off. */
internal fun shouldSaveData(dataSaver: Boolean, metered: Boolean, constrained: Boolean) =
    constrained || (dataSaver && metered)

/** Offline readers can still reveal prepared rows. Only new speculative requests pause. */
internal fun allowPrefetch(online: Boolean, savingData: Boolean) = online && !savingData

/** An edit can replace the pictures under the same ID. Save only a digest, never signed URLs. */
internal val Post.mediaRevealKey: String
    get() {
        val identity = buildString {
            fun field(value: String?) { append(value?.length ?: -1).append(':').append(value) }
            field(network.name)
            field(host)
            field(via)
            field(id)
            for (item in media) {
                field(item.url)
                field(item.thumb)
            }
        }
        return "media:" + app.marumaru.platform.sha256(identity.encodeToByteArray()).toHexString()
    }

/** The poster and the player must agree even when the cover came from an on-device check. */
internal fun Post.hidesMedia(m: Media, blurSensitive: Boolean, revealed: Set<String>): Boolean =
    Has.client.hides(this) || (covered || unchecked || picturesPending || blurSensitive && (m.sensitive || nudity || nsfw)) &&
        (revealed.isEmpty() || mediaRevealKey !in revealed)

/**
 * A video in a feed: its thumbnail, and when it's the most visible video on screen, the video itself playing
 * muted and looping in place. Tapping opens the full player with sound.
 */
@Composable
fun InlineVideo(p: Post, m: Media, modifier: Modifier) {
    val env = LocalPostEnv.current
    val covered = p.hidesMedia(m, env.display.blurSensitive, env.revealed)
    val focus = LocalAutoplay.current.takeUnless { covered }
    val key = p.id + "|" + m.url
    val vm = env.vm
    // Not while another screen is on top, nor while the app is in the background.
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val play = vm != null && focus != null && !LocalCovered.current && resumed && focus.active == key && !vm.savingData && autoplayAllowed(vm.autoplay)
    if (focus != null) DisposableEffect(focus, key) { onDispose { focus.visible.remove(key) } }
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


/** The playing video over its thumbnail, with time left and the mute switch; tapping opens the full player. */
@Composable
internal expect fun PlayingVideo(vm: FeedViewModel, p: Post, m: Media, modifier: Modifier, onOpen: () -> Unit)

/** One switch for every video in the app: unmute here and the next video plays with sound too. */
@Composable
fun MuteButton(vm: FeedViewModel, modifier: Modifier = Modifier) {
    Box(
        modifier.size(34.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f))
            .clickable(onClickLabel = if (vm.videoMuted) "Turn sound on" else "Mute") { vm.toggleVideoMuted() },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            (if (vm.videoMuted) Ix.VolumeSlash else Ix.Volume),
            if (vm.videoMuted) "Sound off" else "Sound on",
            Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White,
        )
    }
}


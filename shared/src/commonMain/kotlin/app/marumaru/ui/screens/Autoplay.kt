package app.marumaru

import app.marumaru.res.*

import org.jetbrains.compose.resources.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.currentStateAsState

/** Which inline video is the one to play: the most visible, once at least 60% of it is on screen. */
class AutoplayFocus {
    val visible = mutableStateMapOf<String, Float>()
    val active by derivedStateOf { visible.entries.filter { it.value >= 0.6f }.maxByOrNull { it.value }?.key }
}

/** True under a screen pushed over the tabs, where nothing should play. */
val LocalCovered = compositionLocalOf { false }

/**
 * [value] as it was when this screen was last uncovered: a screen hidden under another keeps showing that instead of
 * redrawing for every change it can't be seen making, and catches up the moment it's uncovered.
 */
@androidx.compose.runtime.Composable
fun <T> frozenWhileCovered(value: T): T {
    val last = androidx.compose.runtime.remember { arrayOfNulls<Any?>(1).also { it[0] = value } }
    if (!LocalCovered.current) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/** Provided by lists of posts; without one, videos only show their thumbnail. */
val LocalAutoplay = compositionLocalOf<AutoplayFocus?> { null }

/**
 * A video in a feed: its thumbnail, and when it's the most visible video on screen, the video itself playing
 * muted and looping in place. Tapping opens the full player with sound.
 */
@Composable
fun InlineVideo(p: Post, m: Media, modifier: Modifier) {
    val env = LocalPostEnv.current
    val focus = LocalAutoplay.current
    val key = p.id + "|" + m.url
    val vm = env.vm
    val covered = m.sensitive && env.display.blurSensitive && "media:${p.id}" !in env.revealed
    // Not while another screen is on top, nor while the app is in the background.
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val play = vm != null && focus != null && !covered && !LocalCovered.current && resumed && focus.active == key && autoplayAllowed(vm.autoplay)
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

@Composable
private fun PlayingVideo(vm: FeedViewModel, p: Post, m: Media, modifier: Modifier, onOpen: () -> Unit) {
    val v = rememberVideoPlayback(vm, p, m, loop = true)
    if (!v.ready) return
    var left by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(v) {
        while (true) {
            left = v.durationMs.takeIf { it > 0 }?.let { (it - v.positionMs).coerceAtLeast(0) / 1000 }
            kotlinx.coroutines.delay(500)
        }
    }
    Box(modifier) {
        VideoSurface(v, Modifier.matchParentSize(), controls = false, fill = true)
        // The thumbnail stays on top until the first frame is actually drawn.
        if (!v.firstFrame) coil3.compose.AsyncImage(m.thumb ?: m.url, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().clickable(onClickLabel = stringResource(Res.string.watch), onClick = onOpen))
        left?.let { s ->
            androidx.compose.material3.Text(
                "${s / 60}:${(s % 60).toString().padStart(2, '0')}",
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
            .clickable(onClickLabel = if (vm.videoMuted) stringResource(Res.string.turn_sound_on) else stringResource(Res.string.mute)) { vm.toggleVideoMuted() },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            (if (vm.videoMuted) Ix.VolumeSlash else Ix.Volume).vec(),
            if (vm.videoMuted) stringResource(Res.string.sound_off) else stringResource(Res.string.sound_on),
            Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White,
        )
    }
}


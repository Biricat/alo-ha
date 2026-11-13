package app.marumaru

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import app.marumaru.res.*
import io.github.kdroidfilter.composemediaplayer.InitialPlayerState
import io.github.kdroidfilter.composemediaplayer.VideoPlayerState
import io.github.kdroidfilter.composemediaplayer.VideoPlayerSurface
import io.github.kdroidfilter.composemediaplayer.rememberVideoPlayerState
import org.jetbrains.compose.resources.stringResource

/** The system's own player (AVFoundation, Media Foundation or GStreamer) behind the shared playback seam. */
private class SystemPlayback(val state: VideoPlayerState) : VideoPlayback {
    override var ready by mutableStateOf(false)
    override var failed by mutableStateOf<String?>(null)
    override val firstFrame: Boolean get() = ready && !state.isLoading
    override val positionMs: Long get() = (state.currentTime * 1000).toLong().coerceAtLeast(0)
    override val durationMs: Long get() = (state.duration * 1000).toLong().coerceAtLeast(0)
    override fun play(on: Boolean) { if (on) state.play() else state.pause() }
}

@Composable
actual fun rememberVideoPlayback(vm: FeedViewModel, p: Post, m: Media, loop: Boolean, followMute: Boolean, resume: Boolean): VideoPlayback {
    val state = rememberVideoPlayerState()
    val v = remember(m.url, state) { SystemPlayback(state) }
    LaunchedEffect(m.url) {
        val url = runCatching { vm.playableUrl(p, m) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; v.failed = "Couldn't play this video. ${it.friendly}" }.getOrNull()
            ?: return@LaunchedEffect
        state.loop = loop
        state.openUri(url, InitialPlayerState.PLAY)
        if (resume) vm.videoPosition(m.url).takeIf { it > 0 }?.let { at ->
            // Seeking needs the length, known once the video has opened.
            while (state.duration <= 0 && state.error == null) kotlinx.coroutines.delay(100)
            if (state.duration > 0) state.seekTo((at / 1000.0 / state.duration * 1000).toFloat().coerceIn(0f, 1000f))
        }
        v.ready = true
        while (true) {
            if (state.error != null) { v.failed = "Couldn't play this video."; break }
            kotlinx.coroutines.delay(1_000)
        }
    }
    if (followMute) LaunchedEffect(vm.videoMuted) { state.volume = if (vm.videoMuted) 0f else 1f }
    DisposableEffect(state) {
        onDispose {
            if (resume) vm.saveVideoPosition(m.url, v.positionMs, v.durationMs)
            state.stop()
        }
    }
    return v
}

@Composable
actual fun VideoSurface(v: VideoPlayback, modifier: Modifier, controls: Boolean, fill: Boolean) {
    val state = (v as? SystemPlayback)?.state ?: return
    Box(modifier) {
        VideoPlayerSurface(state, Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit)
        // The watch page's controls: play or pause, and where it is (click along the bar to jump).
        if (controls) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (state.isPlaying) state.pause() else state.play() }) {
                Icon(if (state.isPlaying) Ix.Pause.vec() else Ix.Play.vec(), stringResource(if (state.isPlaying) Res.string.pause else Res.string.play), tint = Color.White)
            }
            Slider(state.sliderPos, { state.userDragging = true; state.sliderPos = it }, Modifier.weight(1f), valueRange = 0f..1000f,
                onValueChangeFinished = { state.userDragging = false; state.seekTo(state.sliderPos) })
            Text("${state.positionText} / ${state.durationText}", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Computers aren't on metered connections as a rule; Never still turns autoplay off. */
actual fun autoplayAllowed(mode: AutoplayMode): Boolean = mode != AutoplayMode.Never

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

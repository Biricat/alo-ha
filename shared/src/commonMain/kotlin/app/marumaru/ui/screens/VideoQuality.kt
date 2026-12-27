package app.marumaru.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import app.marumaru.ui.state.FeedViewModel
import kotlin.math.roundToInt

/** A ceiling for adaptive playlists. The player remains free to step down when throughput falls. */
internal data class VideoQuality(val shortSide: Int, val peakBitrate: Int) {
    val longSide get() = (shortSide * 16 + 8) / 9
}

internal fun videoQuality(width: Int, height: Int, aspect: Float?, metered: Boolean, saver: Boolean): VideoQuality {
    val ratio = aspect?.takeIf { it.isFinite() && it > 0f } ?: 16f / 9f
    val pixels = when {
        width <= 0 || height <= 0 -> 720
        ratio >= 1f -> minOf(width / ratio, height.toFloat()).roundToInt()
        else -> minOf(height * ratio, width.toFloat()).roundToInt()
    }
    val ceiling = when {
        metered && saver -> 480
        metered -> 720
        else -> 2160
    }
    return when (minOf(pixels, ceiling)) {
        in 0..360 -> VideoQuality(360, 800_000)
        in 361..480 -> VideoQuality(480, 1_400_000)
        in 481..720 -> VideoQuality(720, 3_000_000)
        in 721..1080 -> VideoQuality(1080, 6_000_000)
        in 1081..1440 -> VideoQuality(1440, 12_000_000)
        else -> VideoQuality(2160, 25_000_000)
    }
}

@Composable
internal fun currentVideoQuality(vm: FeedViewModel, aspect: Float?): VideoQuality {
    val viewport = LocalWindowInfo.current.containerSize
    return videoQuality(viewport.width, viewport.height, aspect, meteredConnection(), vm.dataSaver)
}

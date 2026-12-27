package app.marumaru.ui.screens

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import app.marumaru.platform.Lru

/** A separate observation per URL prevents every image in the feed from recomposing on each load. */
internal class MediaMeasurements(limit: Int) {
    private val sizes = Lru<String, MutableState<Float?>>(limit)

    private fun slot(url: String): MutableState<Float?> {
        sizes[url]?.let { return it }
        val fresh = mutableStateOf<Float?>(null)
        return sizes.putIfAbsent(url, fresh) ?: fresh
    }

    operator fun get(url: String): Float? = slot(url).value

    operator fun set(url: String, aspect: Float) {
        if (aspect.isFinite() && aspect > 0f) slot(url).value = aspect
    }
}

/** Enough measurements for several pages of images, without retaining every media URL ever seen. */
internal val measuredAspect = MediaMeasurements(1024)

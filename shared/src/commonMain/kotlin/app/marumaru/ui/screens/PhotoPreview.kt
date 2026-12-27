package app.marumaru.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.ContentScale
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val Media.validAspect get() = aspect?.takeIf { it.isFinite() && it > 0f }

/** Colors can disclose content. Only an ordinary, visible photo with a real request gets a preview. */
internal fun Post.loadingHash(media: Media, hidden: Boolean, model: String?): String? =
    if (hidden || media.video || model.isNullOrBlank() || media.sensitive || nsfw || picturesPending ||
        covered || unchecked || nudity || cw != null || network == Network.Private
    ) null else media.blurHash

private const val Side = 12
private const val Alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~"

private fun linear(c: Int): Double {
    val s = c / 255.0
    return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
}

private fun srgb(c: Double): Int {
    val value = c.coerceIn(0.0, 1.0)
    val s = if (value <= 0.0031308) value * 12.92 else 1.055 * value.pow(1 / 2.4) - 0.055
    return (255 * s).roundToInt()
}

private val cosine by lazy { Array(Side) { x -> DoubleArray(9) { i -> cos(PI * i * x / Side) } } }

/** https://github.com/woltapp/blurhash/blob/master/Algorithm.md
 * At most 9 × 9 components and a fixed-size output, even for malformed server metadata. */
internal fun decodeBlurHash(hash: String): IntArray? {
    if (hash.length !in 6..166) return null
    val digits = IntArray(hash.length) { Alphabet.indexOf(hash[it]) }
    if (digits.any { it < 0 } || digits[0] > 80) return null
    val width = digits[0] % 9 + 1
    val height = digits[0] / 9 + 1
    val count = width * height
    if (hash.length != 4 + 2 * count) return null
    val dc = (2..5).fold(0) { v, i -> v * 83 + digits[i] }
    if (dc > 0xffffff) return null
    val scale = (digits[1] + 1) / 166.0
    fun ac(part: Int): Double {
        val x = (part - 9) / 9.0
        return x * abs(x) * scale
    }
    val red = DoubleArray(count)
    val green = DoubleArray(count)
    val blue = DoubleArray(count)
    red[0] = linear(dc shr 16)
    green[0] = linear((dc shr 8) and 255)
    blue[0] = linear(dc and 255)
    for (i in 1 until count) {
        val code = digits[4 + 2 * i] * 83 + digits[5 + 2 * i]
        if (code >= 19 * 19 * 19) return null
        red[i] = ac(code / 361)
        green[i] = ac(code / 19 % 19)
        blue[i] = ac(code % 19)
    }
    val basisTable = cosine
    return IntArray(Side * Side) { k ->
        val x = basisTable[k % Side]
        val y = basisTable[k / Side]
        var r = 0.0
        var g = 0.0
        var b = 0.0
        for (i in 0 until count) {
            val basis = x[i % width] * y[i / width]
            r += red[i] * basis
            g += green[i] * basis
            b += blue[i] * basis
        }
        (255 shl 24) or (srgb(r) shl 16) or (srgb(g) shl 8) or srgb(b)
    }
}

@Composable
internal fun PhotoPreview(hash: String, modifier: Modifier) {
    var preview by remember(hash) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(hash) {
        // Let fast cache hits draw directly. Disposal on success or recycling cancels the preview.
        delay(60)
        preview = withContext(Dispatchers.Default) {
            val pixels = decodeBlurHash(hash) ?: return@withContext null
            val bitmap = ImageBitmap(Side, Side)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { isAntiAlias = false }
            pixels.forEachIndexed { i, argb ->
                val x = (i % Side).toFloat()
                val y = (i / Side).toFloat()
                paint.color = Color(argb)
                canvas.drawRect(x, y, x + 1f, y + 1f, paint)
            }
            bitmap
        }
    }
    preview?.let { Image(it, null, modifier, contentScale = ContentScale.FillBounds) }
}

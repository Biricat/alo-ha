@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ai

import app.marumaru.config.AppConfig
import coil3.toBitmap
import coil3.request.SuccessResult
import org.jetbrains.skia.Image
import app.marumaru.platform.shouldEaseOff
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSData
import platform.Foundation.create
import kotlin.coroutines.resume

/**
 * Post understanding on iOS, implemented in Swift in `iosApp`: Vision names what's pictured, the bundled NSFW model
 * (LiteRT) spots nudity, and the bundled Universal Sentence Encoder (MediaPipe) gives the same vectors as Android, so
 * the trained heads and For you's saved state work unchanged.
 */
interface ClassifyBridge {
    /** The sentence vector for [text], or null. */
    fun embed(text: String): List<Float>?

    /** What's in the picture: whether it could be [done] at all, up to 3 specific [labels], and whether it shows [nudity], each only when asked for. */
    fun look(jpeg: NSData, nudity: Boolean, labels: Boolean, done: (read: Boolean, labels: List<String>, nudity: Boolean) -> Unit)

    /** The topic and emotion heads (classifiers.json in the app bundle). */
    fun heads(): String
}

class IosClassifier(private val bridge: ClassifyBridge) : ModelEngine {
    override fun embed(text: String): FloatArray? = bridge.embed(text)?.toFloatArray()
    override fun heads(): String = bridge.heads()

    // The most urgent first, as on Android; two pictures in the models at once, so a slow phone keeps scrolling smoothly.
    private val downloads by lazy { Ranked(if (shouldEaseOff()) AppConfig.PICTURE_DOWNLOADS_EASY else AppConfig.PICTURE_DOWNLOADS) }
    private val models = Ranked(2)

    override suspend fun picture(model: Any, priority: Int, nudity: Boolean, labels: Boolean): Classify.Picture? {
        // Through the picture cache: what the feed already loaded isn't downloaded again, and what it loads next is there.
        val loader = coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE)
        val bytes = downloads.run(priority) {
            val result = withTimeoutOrNull(AppConfig.PICTURE_TIMEOUT_MS) {
                loader.execute(coil3.request.ImageRequest.Builder(coil3.PlatformContext.INSTANCE).data(model).size(320).build())
            } as? SuccessResult ?: return@run null
            // Use the already decoded thumbnail. Private and no-store responses have no disk file.
            val image = Image.makeFromBitmap(result.image.toBitmap())
            try {
                val encoded = image.encodeToData() ?: return@run null
                try { encoded.bytes } finally { encoded.close() }
            } finally { image.close() }
        }?.takeIf { it.isNotEmpty() } ?: return null
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        return models.run(priority) {
            suspendCancellableCoroutine { c -> bridge.look(data, nudity, labels) { read, names, nude -> c.resume(if (read) Classify.Picture(names, nude) else null) } }
        }
    }
}

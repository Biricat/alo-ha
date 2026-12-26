@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ai

import app.marumaru.config.AppConfig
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

    /** What's in the picture: up to 3 specific labels and whether it shows nudity. */
    fun look(jpeg: NSData, done: (labels: List<String>, nudity: Boolean) -> Unit)

    /** The topic and emotion heads (classifiers.json in the app bundle). */
    fun heads(): String
}

class IosClassifier(private val bridge: ClassifyBridge) : ModelEngine {
    override fun embed(text: String): FloatArray? = bridge.embed(text)?.toFloatArray()
    override fun heads(): String = bridge.heads()

    // shortcut: [priority] isn't used yet (Android orders downloads by it); add a ranked queue if pictures lag on iOS.
    override suspend fun picture(url: String, priority: Int): Classify.Picture? {
        // Through the picture cache: what the feed already loaded isn't downloaded again, and what it loads next is there.
        val loader = coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE)
        withTimeoutOrNull(AppConfig.PICTURE_TIMEOUT_MS) {
            loader.execute(coil3.request.ImageRequest.Builder(coil3.PlatformContext.INSTANCE).data(url).size(320).build())
        } ?: return null
        // The cache's own file system: its files aren't readable through FileSystem.SYSTEM on iOS.
        val bytes = loader.diskCache?.let { c -> c.openSnapshot(url)?.use { s -> c.fileSystem.read(s.data) { readByteArray() } } } ?: return null
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        return suspendCancellableCoroutine { c -> bridge.look(data) { labels, nudity -> c.resume(Classify.Picture(labels, nudity)) } }
    }
}

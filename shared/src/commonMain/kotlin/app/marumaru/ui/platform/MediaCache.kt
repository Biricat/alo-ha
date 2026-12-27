package app.marumaru.ui.platform

import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.cacheDir
import app.marumaru.platform.joinPath
import app.marumaru.model.Network
import app.marumaru.model.Post
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.SuccessResult
import kotlinx.coroutines.CancellationException
import okio.Path
import okio.Path.Companion.toPath

internal fun imageDiskCache(directory: Path, limit: Long = 128L * 1024 * 1024): DiskCache =
    DiskCache.Builder().directory(directory).maxSizeBytes(limit).build()

fun ImageLoader.Builder.withMediaCache(
    context: PlatformContext,
    platformComponents: coil3.ComponentRegistry.Builder.() -> Unit,
) = apply {
    memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).weakReferencesEnabled(false).build() }
    diskCache { imageDiskCache(joinPath(cacheDir(), "image_cache").toPath()) }
    components {
        add(MediaCache)
        platformComponents()
    }
}

/** Bind the image to its reader before Coil queues it. Only opaque IDs
 * enter the model and private cache keys. A stale model cannot switch readers. */
private data class AccountImage(val url: String, val host: String, val session: String?)

fun accountImage(url: String, host: String, via: String?): Any =
    AccountImage(url, host, PrivateNet.imageSession(host, via))

internal fun Post.imageModel(url: String?): Any? =
    if (network == Network.Private && !url.isNullOrEmpty()) accountImage(url, host, via) else url

/** Only public requests can use disk. Protected images live in RAM for the current session. */
internal object MediaCache : Interceptor {
    private const val SESSION = "private-session"

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val bound = request.data as? AccountImage
        val url = bound?.url ?: request.data.toString()
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) {
            require(bound == null) { "Invalid private image URL" }
            return chain.proceed()
        }
        val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        val host = bound?.host ?: authority
        val session = if (bound != null) {
            requireNotNull(bound.session).also {
                require(PrivateNet.hasImageSession(host, it)) { "Image account changed" }
            }
        } else PrivateNet.imageSession(host)
        val builder = request.newBuilder()
        if (bound != null) builder.data(url)
        if (session == null) {
            // Avoid the previous URL-only entries, which could include signed-in responses.
            builder.diskCacheKey("public-v2:$url")
        } else {
            builder.memoryCacheKeyExtra(SESSION, session).diskCachePolicy(CachePolicy.DISABLED)
            // External thumbnails stay memory-only. Only the account's own HTTPS origin
            // can exchange this session for credentials in the platform interceptor.
            if (url.startsWith("https://", true) && PrivateNet.hasImageSession(authority, session)) {
                builder.httpHeaders(request.httpHeaders.newBuilder().set(PrivateNet.IMAGE_SESSION_HEADER, session).build())
            }
        }
        val result = chain.withRequest(builder.build()).proceed()
        val valid = if (session == null) PrivateNet.imageSession(host) == null else PrivateNet.hasImageSession(host, session)
        if (!valid) {
            (result as? SuccessResult)?.memoryCacheKey?.let { loader.memoryCache?.remove(it) }
            throw CancellationException("Image account changed")
        }
        return result
    }

    private val loader get() = SingletonImageLoader.get(platformContext())

    fun forgetPrivateImages() {
        val memory = loader.memoryCache ?: return
        val live = PrivateNet.activeImageSessions()
        for (key in memory.keys) {
            val session = key.extras[SESSION] ?: continue
            if (session !in live) memory.remove(key)
        }
    }

    fun clear() {
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}

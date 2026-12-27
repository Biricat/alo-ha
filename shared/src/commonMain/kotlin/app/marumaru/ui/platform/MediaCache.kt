package app.marumaru.ui.platform

import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.cacheDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.urlHost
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

/** Only public requests can use disk. Protected images live in RAM for the current session. */
internal object MediaCache : Interceptor {
    private const val SESSION = "private-session"

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data.toString()
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return chain.proceed()
        val host = urlHost(url)?.lowercase() ?: return chain.proceed()
        val session = PrivateNet.imageSession(host)
        val builder = request.newBuilder()
        if (session == null) {
            // Avoid the previous URL-only entries, which could include signed-in responses.
            builder.diskCacheKey("public-v2:$url")
        } else {
            builder.memoryCacheKeyExtra(SESSION, session)
                .diskCachePolicy(CachePolicy.DISABLED)
                .httpHeaders(request.httpHeaders.newBuilder().set(PrivateNet.IMAGE_SESSION_HEADER, session).build())
        }
        val result = chain.withRequest(builder.build()).proceed()
        if (session != PrivateNet.imageSession(host)) {
            (result as? SuccessResult)?.memoryCacheKey?.let { loader.memoryCache?.remove(it) }
            throw CancellationException("Image account changed")
        }
        return result
    }

    private val loader get() = SingletonImageLoader.get(platformContext())

    fun forgetPrivateImages() {
        val memory = loader.memoryCache ?: return
        memory.keys.filter { SESSION in it.extras }.forEach { memory.remove(it) }
    }

    fun clear() {
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}

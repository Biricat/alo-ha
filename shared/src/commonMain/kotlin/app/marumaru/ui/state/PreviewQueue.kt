package app.marumaru.ui.state

import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.urlHost
import app.marumaru.ui.platform.platformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Precision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class Preview(val url: String, val width: Int, val height: Int)

internal fun publicPreview(url: String): Boolean {
    if (!url.startsWith("https://", ignoreCase = true)) return false
    val host = urlHost(url)?.lowercase() ?: return false
    return PrivateNet.imageSession(host) == null
}

private suspend fun warm(request: Preview) {
    val ctx = platformContext()
    // Keep the normal cache keys and permit the row to reuse a decoded thumbnail.
    // execute follows the lifetime of the caller, including a cancelled swipe.
    SingletonImageLoader.get(ctx).execute(
        ImageRequest.Builder(ctx).data(request.url).size(request.width, request.height)
            .precision(Precision.INEXACT).build(),
    )
}

/** Main-thread only. Leave network and decode capacity to visible rows. A new window
 * supersedes the previous one, including any outstanding transfer. Coil owns eviction
 * and successful results. Failed attempts never enter a separate "already fetched" set. */
internal class PreviewQueue(
    private val scope: CoroutineScope,
    private val allowed: () -> Boolean,
    private val fetch: suspend (Preview) -> Unit = ::warm,
) {
    private var owner: Any? = null
    private var work: Job? = null

    fun update(feed: Any, requests: List<Preview>) {
        if (requests.isEmpty()) return cancel(feed)
        cancel()
        owner = feed
        work = scope.launch {
            // Let visible AsyncImages start first. Don't chase a fling through several screens.
            delay(100)
            for (request in requests) {
                if (!allowed()) break
                // Recheck after any suspension. Protected media is memory-only and must
                // be requested by its actual row with the current account and exact size.
                if (publicPreview(request.url)) fetch(request)
            }
        }
    }

    fun cancel(feed: Any? = null) {
        if (feed != null && feed !== owner) return
        work?.cancel()
        work = null
        owner = null
    }
}

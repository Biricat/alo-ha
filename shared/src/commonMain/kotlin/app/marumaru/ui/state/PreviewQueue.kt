package app.marumaru.ui.state

import app.marumaru.net.normalizedServer
import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.urlHost
import app.marumaru.ui.platform.platformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Precision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

internal data class Preview(val url: String, val width: Int, val height: Int)

/** A thumbnail may live on a different server than its post. Group by the serving
 * authority and never send speculative requests to a signed-in private host. */
internal fun previewServer(url: String): String? {
    if (!url.startsWith("https://", ignoreCase = true) || url.any { it == '\\' || it.isWhitespace() || it.isISOControl() }) return null
    val authority = url.drop(8).substringBefore('/').substringBefore('?').substringBefore('#')
    val server = normalizedServer(authority).ifEmpty { return null }
    // Require the platform parser and the raw authority to agree. Skip ambiguous spellings
    // (including zero-padded ports) instead of widening the set of speculative destinations.
    val host = urlHost(url)?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
    val port = authority.substringAfterLast(']').substringAfterLast(':', "")
    val expected = if (port.isEmpty() || port == "443") host else "$host:$port"
    if (server != expected || PrivateNet.privateImageServer(server)) return null
    return server
}

internal fun publicPreview(url: String) = previewServer(url) != null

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
    // Cancellation is asynchronous. Do not overlap a replacement with transfers
    // still unwinding from a previous window, even when several feeds flip quickly.
    private val window = Mutex()
    private var owner: Any? = null
    private var work: Job? = null

    fun update(feed: Any, requests: List<Preview>) {
        if (requests.isEmpty()) return cancel(feed)
        cancel()
        owner = feed
        val groups = requests.distinctBy { it.url }.groupBy { previewServer(it.url) }
        work = scope.launch {
            // Let visible AsyncImages start first. Don't chase a fling through several screens.
            delay(100)
            window.withLock { loadWindow(groups) }
        }
    }

    private suspend fun loadWindow(groups: Map<String?, List<Preview>>) = coroutineScope {
        val slots = Semaphore(2)
        // Each server runs serially. Take a permit per image so a slow host
        // cannot block unrelated previews behind another of its own requests.
        for ((server, items) in groups) {
            if (server == null) continue
            launch {
                for (request in items) slots.withPermit {
                    if (!isActive || !allowed()) return@launch
                    // Sign-in or a change of account can happen while waiting for a permit.
                    if (previewServer(request.url) == server) {
                        try {
                            fetch(request)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Speculation is best effort. The visible row can still retry.
                        }
                    }
                }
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

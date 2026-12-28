package app.marumaru.ui.state

import app.marumaru.net.HttpError
import app.marumaru.platform.nowMillis
import app.marumaru.platform.parseHttpDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Owned by the feed's main dispatcher. Keep aggregates in memory, never requests, post IDs or accounts.
 * Pass the actual server authority including its port. One API or a relay can serve many authors. */
internal class HostTimings(
    private val clock: () -> Long = ::nowMillis,
    private val connection: () -> String = { "default" },
) {
    private data class Key(val host: String, val operation: String, val connection: String)
    private data class Reading(val ms: Long, val useful: Double, val at: Long)
    private val samples = linkedMapOf<Key, Reading>()
    // Retry-After applies even if the connection changes.
    private val retryAt = linkedMapOf<String, Long>()
    private var rotation = 0

    fun clear() {
        samples.clear()
        retryAt.clear()
        rotation = 0
    }

    private fun server(host: String) = host.trim().lowercase().trimEnd('.')
    private fun recent(key: Key, now: Long) = samples[key]?.takeIf { now - it.at in 0L until 30 * 60_000L }

    fun record(
        host: String, elapsedMs: Long, useful: Int, failed: Boolean = false, retryAfterMs: Long = 0L,
        operation: String = "trends", connectionClass: String = connection(),
    ) {
        val name = server(host)
        if (name.isEmpty() || name.any { it in "/@?#" }) return
        val now = clock()
        if (failed) {
            val until = now + retryAfterMs.coerceIn(60_000L, 86_400_000L)
            retryAt[name] = maxOf(retryAt[name] ?: 0L, until)
            if (retryAt.size > 512) retryAt.remove(retryAt.keys.first())
            return
        }
        val key = Key(name, operation, connectionClass)
        val prior = recent(key, now)
        val ms = elapsedMs.coerceIn(1L, 60_000L)
        val count = useful.coerceIn(0, 8).toDouble()
        // Weight the most recent read strongly so a changed host can overtake an old favorite.
        samples.remove(key)
        samples[key] = if (prior == null) Reading(ms, count, now)
        else Reading((prior.ms + ms * 2) / 3, (prior.useful + count * 2) / 3, now)
        if (samples.size > 512) samples.remove(samples.keys.first())
    }

    fun eligible(host: String): Boolean = (retryAt[server(host)] ?: 0L) <= clock()

    fun estimate(host: String, operation: String = "trends", connectionClass: String = connection()): Long? =
        recent(Key(server(host), operation, connectionClass), clock())?.ms

    fun priority(host: String, operation: String, connectionClass: String = connection()): Int {
        val sample = recent(Key(server(host), operation, connectionClass), clock()) ?: return 0
        return if (sample.useful >= 0.5) -(sample.useful * 1_000_000 / sample.ms).toInt() else sample.ms.toInt()
    }

    /** Speculative reads only. Reserve every fourth slot for a rotating host, even a previously slow one. */
    fun order(hosts: List<String>, operation: String = "trends", connectionClass: String = connection()): List<String> {
        val now = clock()
        val candidates = hosts.distinctBy(::server).filter { (retryAt[server(it)] ?: 0L) <= now }
        if (candidates.size < 2) return candidates
        val preferred = candidates.sortedBy { priority(it, operation, connectionClass) }
        if (candidates.size <= 3) return preferred
        val start = rotation % candidates.size
        rotation = (rotation + 1) % 1_000_000
        val result = linkedSetOf<String>()
        var next = 0
        var fair = start
        while (result.size < candidates.size) {
            if (result.size % 4 == 3) {
                while (!result.add(candidates[fair % candidates.size])) fair++
                fair++
            } else {
                while (!result.add(preferred[next++])) { /* already in a rotating slot */ }
            }
        }
        return result.toList()
    }
}

internal fun hostRetryDelay(error: Throwable): Long {
    val retry = (error as? HttpError)?.retryAfter?.trim() ?: return 0L
    return retry.toLongOrNull()?.coerceIn(0L, 86_400L)?.times(1000)
        ?: parseHttpDate(retry)?.let { (it.toEpochMilliseconds() - nowMillis()).coerceAtLeast(0L) } ?: 0L
}

/** Workers inherit the caller's serial dispatcher. Only the read switches to IO.
 * All active tabs share the same request budget. A slow server never gates the next ready result. */
internal suspend fun <T> readHosts(
    hosts: List<String>, slots: Semaphore, active: () -> Boolean, read: suspend (String) -> T, deliver: suspend (String, T) -> Unit,
) = coroutineScope {
    val pending = hosts.iterator()
    repeat(minOf(hosts.size, 3)) {
        launch {
            while (active() && pending.hasNext()) {
                val host = pending.next()
                val result = slots.withPermit { if (!active()) return@launch else read(host) }
                if (active()) deliver(host, result)
            }
        }
    }
}

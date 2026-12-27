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
    enum class Outcome { Fresh, Empty, NoMatches, Failed }
    data class Attempt(val outcome: Outcome, val elapsedMs: Long, val at: Long)
    private val attempts = linkedMapOf<Key, Attempt>()
    // Retry-After applies even if the connection changes.
    private val retryAt = linkedMapOf<String, Long>()
    // Only explicit server limits prevent a manual retry. A failed connection may already be back.
    private val limitedUntil = linkedMapOf<String, Long>()
    private val slots = Semaphore(8)

    /** Check again once a slot is free. A sibling account may have just received a rate limit. */
    suspend fun <T> readPage(host: String?, read: suspend () -> T): T = slots.withPermit {
        if (host != null && (limitedUntil[server(host)] ?: 0L) > clock()) throw HttpError(429, "", "HTTP 429")
        read()
    }
    // Independent turns for interleaved directories and operations. Key each pool by its first host.
    private val rotation = linkedMapOf<Key, Int>()

    fun clear() {
        samples.clear()
        attempts.clear()
        retryAt.clear()
        limitedUntil.clear()
        rotation.clear()
    }

    /** Input is the bare authority of an HTTPS request. Never key a reading by a URL or credentials. */
    fun server(host: String): String {
        val value = host.trim().lowercase()
        if (value.any { it.isWhitespace() || it.isISOControl() || it in "/\\@?#" }) return ""
        // Colons inside an IPv6 literal are part of its address.
        val hasPort = value.lastIndexOf(':') > value.lastIndexOf(']')
        val name = (if (hasPort) value.substringBeforeLast(':') else value).trimEnd('.')
        if (name.isEmpty()) return ""
        if (name.startsWith('[')) {
            if (!name.endsWith(']') || ':' !in name) return ""
        } else if (name.any { it in ":[]" }) return ""
        if (!hasPort) return name
        val digits = value.substringAfterLast(':')
        if (digits.any { it !in '0'..'9' }) return ""
        val port = digits.toIntOrNull()?.takeIf { it in 1..65535 } ?: return ""
        return if (port == 443) name else "$name:$port"
    }

    /** Fetch duration is known before moderation. Only credit rows that actually entered the reserve. */
    inner class UpdateRead {
        private val startedOn = connection()
        private var elapsed: Long? = null
        private var returned = 0
        fun received(ms: Long, size: Int) {
            elapsed = ms
            returned = size
        }
        fun complete(host: String?, operation: String, useful: Int) {
            val ms = elapsed ?: return
            if (host != null && startedOn == connection()) record(host, ms, useful, operation = operation, returned = returned)
        }
    }

    private fun recent(key: Key, now: Long) = samples[key]?.takeIf { now - it.at in 0L until 30 * 60_000L }

    /** A network handoff makes latency ambiguous, but cannot lift a server's Retry-After. */
    fun failure(host: String, operation: String, startedOn: String, elapsedMs: Long, error: Throwable?) {
        if (error?.accountFailure() == true) return
        val retryAfterMs = error?.let(::hostRetryDelay) ?: 0L
        if (startedOn != connection() && retryAfterMs <= 0L && (error as? HttpError)?.code != 429) return
        if (retryAfterMs > 0L || (error as? HttpError)?.code == 429) {
            val name = server(host)
            if (name.isEmpty()) return
            val until = clock() + retryAfterMs.coerceAtLeast(60_000L)
            limitedUntil[name] = maxOf(limitedUntil.remove(name) ?: 0L, until)
            if (limitedUntil.size > 512) limitedUntil.remove(limitedUntil.keys.first())
        }
        record(host, elapsedMs, 0, failed = true, retryAfterMs = retryAfterMs,
            operation = operation, connectionClass = startedOn)
    }

    fun record(
        host: String, elapsedMs: Long, useful: Int, failed: Boolean = false, retryAfterMs: Long = 0L,
        operation: String = "trends", connectionClass: String = connection(), returned: Int = useful,
    ) {
        val name = server(host)
        if (name.isEmpty()) return
        val now = clock()
        val key = Key(name, operation, connectionClass)
        val outcome = when {
            failed -> Outcome.Failed
            useful > 0 -> Outcome.Fresh
            returned > 0 -> Outcome.NoMatches
            else -> Outcome.Empty
        }
        attempts.remove(key)
        attempts[key] = Attempt(outcome, elapsedMs.coerceAtLeast(0), now)
        if (attempts.size > 512) attempts.remove(attempts.keys.first())
        if (failed) {
            // A fast error is not a fast page. Do not update latency, yield, or the last success time.
            val until = now + retryAfterMs.coerceIn(60_000L, 86_400_000L)
            retryAt[name] = maxOf(retryAt.remove(name) ?: 0L, until)
            if (retryAt.size > 512) retryAt.remove(retryAt.keys.first())
            return
        }
        val prior = recent(key, now)
        val ms = elapsedMs.coerceIn(1L, 60_000L)
        val count = useful.coerceIn(0, 8).toDouble()
        // Weight the most recent read strongly so a changed host can overtake an old favorite.
        samples.remove(key)
        samples[key] = if (prior == null) Reading(ms, count, now)
        else Reading((prior.ms + ms * 2) / 3, (prior.useful + count * 2) / 3, now)
        if (samples.size > 512) samples.remove(samples.keys.first())
    }

    fun eligible(host: String): Boolean = server(host).let { it.isNotEmpty() && (retryAt[it] ?: 0L) <= clock() }

    fun lastAttempt(host: String, operation: String = "trends"): Attempt? =
        attempts[Key(server(host), operation, connection())]?.takeIf { clock() - it.at in 0L until 30 * 60_000L }

    fun estimate(host: String, operation: String = "trends", connectionClass: String = connection()): Long? =
        recent(Key(server(host), operation, connectionClass), clock())?.ms

    /** Use a productive first page until this connection has an actual paging measurement. */
    fun pageLatency(host: String, operation: String): Long? {
        val older = pagingOperation(operation)
        val key = if (lastAttempt(host, older) != null) older else operation
        return if (lastAttempt(host, key)?.outcome == Outcome.Fresh) estimate(host, key) else null
    }

    fun priority(host: String, operation: String, connectionClass: String = connection()): Int =
        priority(Key(server(host), operation, connectionClass), clock())

    private fun priority(key: Key, now: Long): Int {
        if (key.host.isEmpty() || (retryAt[key.host] ?: 0L) > now) return Int.MAX_VALUE
        val sample = recent(key, now) ?: return 0
        return if (sample.useful >= 0.5) -(sample.useful * 1_000_000 / sample.ms).toInt() else sample.ms.toInt()
    }

    /** Home takes just three hosts. Keep two preferred reads and rotate the third through the rest. */
    fun order(hosts: List<String>, operation: String = "trends", connectionClass: String = connection()): List<String> {
        val now = clock()
        val seen = hashSetOf<String>()
        // Score each authority once at the same instant. Keep its original spelling for the request.
        val candidates = hosts.mapNotNull { host ->
            val name = server(host)
            if (!seen.add(name)) return@mapNotNull null
            val score = priority(Key(name, operation, connectionClass), now)
            if (score == Int.MAX_VALUE) null else host to score
        }
        val ordered = candidates.sortedBy { it.second }.mapTo(mutableListOf()) { it.first }
        if (ordered.size <= 3) return ordered
        val pool = Key(server(hosts.first()), operation, connectionClass)
        val turn = rotation.remove(pool) ?: 0
        rotation[pool] = (turn + 1) % (ordered.size - 2)
        if (rotation.size > 512) rotation.remove(rotation.keys.first())
        val index = 2 + turn % (ordered.size - 2)
        ordered.add(2, ordered.removeAt(index))
        return ordered
    }
}

/** Reading older rows says nothing about how often the server has new posts. Never store the cursor. */
internal fun pagingOperation(operation: String) = "$operation:older"

/** Match the expired-token response handled by Sources.authed. Explicit rate limits still apply. */
internal fun Throwable.accountFailure() = this is HttpError && retryAfter.isNullOrBlank() &&
    (code == 401 || code == 403 || code == 400 && "Expired" in body)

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

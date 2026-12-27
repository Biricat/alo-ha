package app.marumaru.features

import app.marumaru.model.Account
import app.marumaru.model.Notice
import app.marumaru.net.HttpError
import app.marumaru.platform.nowMillis
import app.marumaru.platform.parseHttpDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Coalesce overlapping reads for one authenticated session and page. Keep no response cache. */
internal class InboxReads(private val clock: () -> Long = ::nowMillis) {
    private val lock = Mutex()
    private val requests = mutableMapOf<Pair<Account, String?>, CompletableDeferred<List<Notice>>>()
    private val retryAt = mutableMapOf<String, Long>()

    suspend fun fetch(account: Account, cursor: String?, read: suspend () -> List<Notice>): List<Notice> {
        val key = account to cursor
        val mine = CompletableDeferred<List<Notice>>()
        val shared = lock.withLock {
            val now = clock()
            retryAt.entries.removeAll { it.value <= now }
            if (account.key in retryAt) throw HttpError(429, "", "HTTP 429")
            requests.getOrPut(key) { mine }
        }
        if (shared !== mine) return shared.await()
        try {
            return read().also { mine.complete(it) }
        } catch (error: Throwable) {
            mine.completeExceptionally(error)
            if (error is HttpError && (error.code == 429 || error.code == 503)) {
                val now = clock()
                val retry = error.retryAfter?.trim()
                val until = retry?.toLongOrNull()?.takeIf { it >= 0 }?.let { now + it.coerceAtMost(86400) * 1000 }
                    ?: retry?.let { runCatching { parseHttpDate(it)?.toEpochMilliseconds() }.getOrNull() }
                    ?: (now + 60_000)
                lock.withLock { retryAt[account.key] = maxOf(retryAt[account.key] ?: 0, until) }
            }
            throw error
        } finally {
            withContext(NonCancellable) { lock.withLock { requests.remove(key) } }
        }
    }
}

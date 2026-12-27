package app.marumaru.features

import app.marumaru.CommentGuard
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.FilterSpec
import app.marumaru.model.Notice
import app.marumaru.net.json
import app.marumaru.platform.keyValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Polls and private wake-ups share a cursor. Multiple events may have the same server timestamp. */
object InboxCheck {
    private val checks = Mutex()

    internal fun fresh(notices: List<Notice>, since: Long, ids: Set<String>?): List<Notice> =
        if (since < 0) emptyList() else notices.filter {
            val at = it.at.toEpochMilliseconds()
            at > since || (at == since && ids != null && it.id !in ids)
        }

    private fun record(a: Account, notices: List<Notice>, since: Long) {
        val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: 0L
        if (newest < since) return
        val seen = keyValues("push")
        val ids = notices.filter { it.at.toEpochMilliseconds() == newest }.map { it.id }.toSet()
        val previous = if (since == newest) seen.getStringSet("ids:" + a.key, null).orEmpty() else emptySet()
        seen.edit {
            putLong(a.key, newest)
            putStringSet("ids:" + a.key, previous + ids)
        }
    }

    internal suspend fun baseline(a: Account) = checks.withLock {
        if (keyValues("push").getLong(a.key, -1) < 0)
            record(a, Social.notifications(a, renewed = {}), -1)
    }

    suspend fun run(privateWake: Boolean = false, show: (Account, Notice) -> Unit) = checks.withLock {
        if (privateWake && !PrivatePush.enabled()) return@withLock
        val store = AccountStore()
        var accounts = store.load()
        val seen = keyValues("push")
        // Blocks and mutes (yours and your accounts') apply to phone notifications too.
        val filter = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        for (a in accounts) {
            if (privateWake && !PrivatePush.owns(a)) continue
            val notices = runCatching {
                withContext(Dispatchers.IO) {
                    Social.notifications(a, renewed = { renewed -> accounts = accounts.map { if (it.key == renewed.key) renewed else it }; store.save(accounts) })
                }
            }.getOrNull() ?: continue
            val since = seen.getLong(a.key, -1)
            // The first run only records where we are, so installing doesn't flood the shade.
            val fresh = fresh(notices, since, seen.getStringSet("ids:" + a.key, null))
            val removed = runCatching { CommentGuard.check(a, fresh) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) } }.getOrDefault(emptySet())
            fresh.filter { it.post?.id !in removed && !filter.hidesNotice(it) }.take(5).forEach { show(a, it) }
            record(a, notices, since)
        }
    }

    /** The notification's title, the same on every platform: who, and what kind. */
    fun title(a: Account, n: Notice) = (n.who?.name ?: a.network.label) + " · " + n.kind.label.lowercase()
}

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

/**
 * Notifications without a push server: the timed check (Android's WorkManager, iOS's background refresh) looks at
 * each account's notifications and hands the new ones to [run]'s show. shortcut: polling, not real push;
 * UnifiedPush/Web Push would be instant but needs a distributor.
 */
object InboxCheck {
    suspend fun run(show: (Account, Notice) -> Unit) {
        val store = AccountStore()
        var accounts = store.load()
        val seen = keyValues("push")
        // Blocks and mutes (yours and your accounts') apply to phone notifications too.
        val filter = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        for (a in accounts) {
            val notices = runCatching {
                withContext(Dispatchers.IO) {
                    Social.notifications(a, renewed = { renewed -> accounts = accounts.map { if (it.key == renewed.key) renewed else it }; store.save(accounts) })
                }
            }.getOrNull() ?: continue
            val since = seen.getLong(a.key, -1)
            val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: continue
            // The first run only records where we are, so installing doesn't flood the shade.
            val fresh = if (since >= 0) notices.filter { it.at.toEpochMilliseconds() > since } else emptyList()
            val removed = runCatching { CommentGuard.check(a, fresh) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) } }.getOrDefault(emptySet())
            fresh.filter { it.post?.id !in removed && !filter.hidesNotice(it) }.take(5).forEach { show(a, it) }
            seen.edit { putLong(a.key, maxOf(newest, since)) }
        }
    }

    /** The notification's title, the same on every platform: who, and what kind. */
    fun title(a: Account, n: Notice) = (n.who?.name ?: a.network.label) + " · " + n.kind.label.lowercase()
}

package app.marumaru.features

import app.marumaru.CommentGuard
import app.marumaru.ai.Classify
import app.marumaru.config.Brand
import kotlinx.coroutines.CancellationException
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.FilterSpec
import app.marumaru.model.Notice
import app.marumaru.model.Network
import app.marumaru.model.NoticeKind
import app.marumaru.net.json
import app.marumaru.platform.keyValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One sequential inbox or guard pass. Later requests use the session that actually renewed. */
internal class CheckSession(
    initial: Account,
    private val store: AccountStore? = null,
    private val onRenewed: Renewed = {},
) {
    var account = initial
        private set

    /** A host failure is local to this account. Expiration stops the whole background pass. */
    suspend inline fun <T> attempt(block: () -> T): T? {
        currentCoroutineContext().ensureActive()
        val result = try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        currentCoroutineContext().ensureActive()
        return result
    }

    fun renewed(next: Account) {
        account = if (store == null) next
        else checkNotNull(store.renew(account, next)) { "Account changed during the check" }
        onRenewed(account)
    }

    /** A synchronous lookup can return after cancellation. Check again before a follow-up request. */
    suspend fun requestGuard(): () -> Unit {
        val context = currentCoroutineContext()
        return {
            context.ensureActive()
            check(current()) { "Account changed during the check" }
        }
    }

    fun current() = store == null || store.loadOrNull().orEmpty().any {
        it.key == account.key && it.token == account.token && it.refresh == account.refresh
    }
}

/** Polls and private wake-ups share a cursor. Multiple events may have the same server timestamp. */
object InboxCheck {
    private val checks = Mutex()

    /** Wait for any in-flight check before clearing its cursor and removing the last delivered alert. */
    suspend fun forget(account: Account, clearAlerts: (Account) -> Unit) = checks.withLock {
        if (AccountStore().loadOrNull()?.any { it.key == account.key } != false) return@withLock
        keyValues("push").edit {
            remove(account.key)
            remove("ids:" + account.key)
        }
        clearAlerts(account)
    }

    internal fun fresh(notices: List<Notice>, since: Long, ids: Set<String>?): List<Notice> =
        if (since < 0) emptyList() else notices.filter {
            val at = it.at.toEpochMilliseconds()
            at > since || (at == since && ids != null && it.id !in ids)
        }.distinctBy { it.id }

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

    /** Apply the same on-device text labels before delivery, inbox display and opening a tap.
     * Never download notification media for classification. */
    suspend fun labelled(notices: List<Notice>, filter: FilterSpec): List<Notice> {
        if (notices.isEmpty() || !Brand.TOPICS ||
            (!filter.rules(null).hasLabels && filter.accountContent.values.none { it.hasLabels }) ||
            !keyValues("settings").getBoolean("understandPosts", true)) return notices
        val posts = notices.mapNotNull { it.post }
        val labelled = try {
            Classify.tag(posts, images = false).iterator()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return notices
        }
        // Classify.tag preserves input order. An ID can repeat across servers or accounts.
        return notices.map { n -> if (n.post == null) n else n.copy(post = labelled.next()) }
    }

    /** Both platform workers use the same account and renewal checks when inbox polling is off. */
    suspend fun guardOnly() = checks.withLock {
        val store = AccountStore()
        CommentGuard.run(store.load().map { CheckSession(it, store) })
        Unit
    }

    suspend fun run(privateWake: Boolean = false, show: (Account, Notice) -> Unit) = checks.withLock {
        if (privateWake && !PrivatePush.enabled()) return@withLock
        val store = AccountStore()
        val sessions = store.load().map { CheckSession(it, store) }
        // A private wake never starts public moderation work. On a timed run use the same Bluesky
        // response for both features, including replies older than the notification cursor.
        val moderate = !privateWake && CommentGuard.rules() != null
        val seen = keyValues("push")
        // Blocks and mutes (yours and your accounts') apply to phone notifications too.
        val filter = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        for (session in sessions) {
            val a = session.account
            if (privateWake && !PrivatePush.owns(a)) continue
            if (!session.current()) continue
            val notices = session.attempt {
                withContext(Dispatchers.IO) {
                    Social.notifications(a, session::renewed, checkActive = session.requestGuard())
                }
            } ?: continue
            val since = seen.getLong(a.key, -1)
            // The first run only records where we are, so installing doesn't flood the shade.
            val fresh = fresh(notices, since, seen.getStringSet("ids:" + a.key, null))
            val removed = if (moderate && a.network == Network.Bluesky) {
                session.attempt { CommentGuard.check(session, notices) }.orEmpty()
            } else emptySet()
            val visible = labelled(fresh, filter).filter { it.post?.id !in removed && !filter.hidesNotice(it) }.take(5)
            if (!session.current()) continue
            currentCoroutineContext().ensureActive()
            visible.forEach { show(session.account, it) }
            record(a, notices, since)
        }
        // PeerTube checks video comments directly. It has no equivalent inbox response to reuse.
        if (moderate) CommentGuard.run(sessions.filter { it.account.network == Network.PeerTube })
        Unit
    }

    data class Preview(val title: String, val text: String)

    /** Both platforms build the preview locally, after inbox filtering. */
    fun preview(a: Account, n: Notice): Preview {
        if (PrivatePush.owns(a)) return privatePreview(n)
        val title = (n.who?.name ?: a.network.label) + " · " + n.kind.label.lowercase()
        return Preview(title, n.text.ifBlank { a.handle })
    }

    internal fun privatePreview(n: Notice): Preview {
        val post = n.post
        val sender = n.who?.name?.takeIf { it.isNotBlank() }
            ?: n.who?.handle?.takeIf { it.isNotBlank() }
            ?: post?.author?.takeIf { it.isNotBlank() && (n.kind == NoticeKind.Reply || n.kind == NoticeKind.Mention) }
            ?: "Someone"
        val who = sender.trim().replace(Regex("""\s+"""), " ")
        // A stored summary can still quote a deleted comment. Only quote the currently visible post.
        val body = post?.takeUnless { it.nsfw || !it.cw.isNullOrBlank() || it.media.any { m -> m.sensitive } }
            ?.text?.trim().orEmpty()
        return when (n.kind) {
            NoticeKind.Reply -> Preview("$who replied", body.ifBlank { "Open your inbox to view the reply" })
            NoticeKind.Mention -> Preview("$who mentioned you", body.ifBlank { "Open your inbox to view the mention" })
            NoticeKind.Reaction -> Preview(who, "Liked your post")
            NoticeKind.Follow -> Preview(who, "Followed you")
            NoticeKind.Repost -> Preview(who, "Reposted your post")
            NoticeKind.Other -> Preview(who, n.text.ifBlank { "New activity in your inbox" })
        }
    }
}

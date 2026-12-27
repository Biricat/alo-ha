package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.ai.Classify
import app.marumaru.features.CheckSession
import app.marumaru.features.PostActions
import app.marumaru.features.Renewed
import app.marumaru.features.Social
import app.marumaru.features.Sources
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.CommentRules
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Post
import app.marumaru.model.RuleAction
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.networks.peertube.peertubePost
import app.marumaru.platform.keyValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Your comment rules, enforced on their own: new replies to your posts are checked and unwelcome ones removed
 * without you opening anything, so other people see them for as short a time as possible.
 *
 * - Bluesky: replies found in your notifications are hidden for everyone (threadgate).
 * - PeerTube: comments on your 10 newest videos are deleted.
 * Other networks don't let a post's author remove replies, so there the rules only hide them from you.
 */
object CommentGuard {
    private fun prefs() = keyValues("settings")

    fun rules(): CommentRules? = prefs().getString("commentRules", null)
        ?.let { runCatching { Json.decodeFromString<CommentRules>(it) }.getOrNull() }
        ?.takeIf { it.on && it.action == RuleAction.Remove }

    /** Checks every account's recent replies; returns the ids of the replies it removed. */
    suspend fun run(accounts: List<Account>, renewed: Renewed): Set<String> =
        withContext(Dispatchers.IO) {
            // Validating the active session reads encrypted account storage.
            val store = AccountStore()
            run(accounts.map { CheckSession(it, store, renewed) })
        }

    internal suspend fun run(sessions: List<CheckSession>): Set<String> {
        if (rules() == null) return emptySet()
        return sessions.flatMap { session ->
            val a = session.account
            session.attempt {
                when {
                    a.network != Network.Bluesky && a.network != Network.PeerTube -> emptySet()
                    !session.current() -> emptySet()
                    a.network == Network.Bluesky -> {
                        val notices = withContext(Dispatchers.IO) {
                            Social.notifications(a, session::renewed, checkActive = session.requestGuard())
                        }
                        check(session, notices)
                    }
                    else -> peertube(session)
                }
            }.orEmpty()
        }.toSet()
    }

    /** Bluesky replies among [notices] that break the rules, hidden for everyone. */
    internal suspend fun check(session: CheckSession, notices: List<Notice>): Set<String> {
        val a = session.account
        if (a.network != Network.Bluesky || !session.current()) return emptySet()
        val replies = notices.mapNotNull { n -> n.post?.takeIf { n.kind == NoticeKind.Reply && it.authorId != a.extra && it.replyRoot?.first?.startsWith("at://${a.extra}/") == true } }
        return enforce(session, replies) { p, guard ->
            val (uri, cid) = p.replyRoot!!
            PostActions.removeReply(session.account, p.copy(id = "bsky:$uri", nativeId = uri, cid = cid), p, session::renewed, guard)
        }
    }

    private suspend fun peertube(session: CheckSession): Set<String> {
        val a = session.account
        val me = a.handle.removePrefix("@").lowercase()
        val guard = session.requestGuard()
        val videos = withContext(Dispatchers.IO) {
            Sources.authed(a, session::renewed, guard) { t ->
                guard()
                get("https://${a.host}/api/v1/users/me/videos?count=10&sort=-publishedAt", t)["data"].list.map { peertubePost(a.host, it, a.key) }
            }
        }
        return videos.flatMap { v ->
            val comments = withContext(Dispatchers.IO) {
                guard()
                Social.thread(v, session.account, session::renewed)
            }.replies.map { it.first }
                .filter { c -> c.handle.removePrefix("@").lowercase().let { h -> h != me && h != "$me@${a.host}" } } // never your own
            enforce(session, comments) { c, guard -> PostActions.removeReply(session.account, v, c, session::renewed, guard) }
        }.toSet()
    }

    /** A reply opened on screen needs the same session checks as background moderation. */
    suspend fun removeVisible(
        a: Account, root: Post, reply: Post, renewed: Renewed, allowed: () -> Boolean,
    ): Boolean {
        val session = CheckSession(a, AccountStore(), renewed)
        return session.attempt {
            withContext(Dispatchers.IO) {
                val guard = session.requestGuard()
                PostActions.removeReply(a, root, reply, session::renewed) {
                    guard()
                    check(allowed()) { "Reply no longer matches the active rules" }
                }
            }
        } == true
    }

    private fun trusted() = keyValues("home").getString("filter", null)
        ?.let { json.decodeFromString<FilterSpec>(it) } ?: FilterSpec()

    /** Labels [replies], removes the rule-breakers not already removed, and remembers them. */
    private suspend fun enforce(session: CheckSession, replies: List<Post>, remove: (Post, () -> Unit) -> Boolean): Set<String> {
        val rules = rules() ?: return emptySet()
        val p = prefs()
        val done = p.getStringSet("guardRemoved", emptySet())!!
        // Trusted people and servers are never removed.
        val trust = trusted()
        val todo = replies.filter { it.id !in done && !trust.trusts(it) }
        if (todo.isEmpty()) return emptySet()
        val labelled = if (Brand.TOPICS && p.getBoolean("understandPosts", true)) Classify.tag(todo, Brand.PICTURE_CHECKS && p.getBoolean("understandImages", true)) else todo
        val removed = labelled.filter { rules.broken(it) != null }
            .filter { reply ->
                session.attempt {
                    withContext(Dispatchers.IO) {
                        val guard = session.requestGuard()
                        remove(reply) {
                            guard()
                            check(rules() == rules && !trusted().trusts(reply)) { "Moderation rules changed" }
                        }
                    }
                } == true
            }.map { it.id }.toSet()
        if (removed.isNotEmpty()) p.edit { putStringSet("guardRemoved", (done + removed).toList().takeLast(3000).toSet()) }
        return removed
    }
}

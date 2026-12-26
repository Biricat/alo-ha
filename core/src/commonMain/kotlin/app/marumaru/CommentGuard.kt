package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.ai.Classify
import app.marumaru.features.PostActions
import app.marumaru.features.Renewed
import app.marumaru.features.Social
import app.marumaru.features.Sources
import app.marumaru.model.Account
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
    suspend fun run(accounts: List<Account>, renewed: Renewed): Set<String> {
        if (rules() == null) return emptySet()
        return accounts.flatMap { a ->
            runCatching {
                when (a.network) {
                    Network.Bluesky -> check(a, withContext(Dispatchers.IO) { Social.notifications(a, renewed) }, renewed)
                    Network.PeerTube -> peertube(a, renewed)
                    else -> emptySet()
                }
            }.getOrDefault(emptySet())
        }.toSet()
    }

    /** Bluesky replies among [notices] that break the rules, hidden for everyone. */
    suspend fun check(a: Account, notices: List<Notice>, renewed: Renewed): Set<String> {
        if (a.network != Network.Bluesky) return emptySet()
        val replies = notices.mapNotNull { n -> n.post?.takeIf { n.kind == NoticeKind.Reply && it.authorId != a.extra && it.replyRoot?.first?.startsWith("at://${a.extra}/") == true } }
        return enforce(replies) { p ->
            val (uri, cid) = p.replyRoot!!
            PostActions.removeReply(a, p.copy(id = "bsky:$uri", nativeId = uri, cid = cid), p, renewed)
        }
    }

    private suspend fun peertube(a: Account, renewed: Renewed): Set<String> {
        val me = a.handle.removePrefix("@").lowercase()
        val videos = withContext(Dispatchers.IO) {
            Sources.authed(a, renewed) { t -> get("https://${a.host}/api/v1/users/me/videos?count=10&sort=-publishedAt", t)["data"].list.map { peertubePost(a.host, it, a.key) } }
        }
        return videos.flatMap { v ->
            val comments = withContext(Dispatchers.IO) { Social.thread(v, a, renewed) }.replies.map { it.first }
                .filter { c -> c.handle.removePrefix("@").lowercase().let { h -> h != me && h != "$me@${a.host}" } } // never your own
            enforce(comments) { c -> PostActions.removeReply(a, v, c, renewed) }
        }.toSet()
    }

    /** Labels [replies], removes the rule-breakers not already removed, and remembers them. */
    private suspend fun enforce(replies: List<Post>, remove: (Post) -> Boolean): Set<String> {
        val rules = rules() ?: return emptySet()
        val p = prefs()
        val done = p.getStringSet("guardRemoved", emptySet())!!
        // Trusted people and servers are never removed.
        val trust = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        val todo = replies.filter { it.id !in done && !trust.trusts(it) }
        if (todo.isEmpty()) return emptySet()
        val labelled = if (Brand.TOPICS && p.getBoolean("understandPosts", true)) Classify.tag(todo, Brand.PICTURE_CHECKS && p.getBoolean("understandImages", true)) else todo
        val removed = labelled.filter { rules.broken(it) != null }
            .filter { r -> runCatching { withContext(Dispatchers.IO) { remove(r) } }.getOrDefault(false) }.map { it.id }.toSet()
        if (removed.isNotEmpty()) p.edit { putStringSet("guardRemoved", (done + removed).toList().takeLast(3000).toSet()) }
        return removed
    }
}

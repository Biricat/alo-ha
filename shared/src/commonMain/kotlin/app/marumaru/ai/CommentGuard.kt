package app.marumaru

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
    suspend fun run(accounts: List<Account>): Set<String> {
        if (rules() == null) return emptySet()
        return accounts.flatMap { a ->
            runCatching {
                when (a.network) {
                    Network.Bluesky -> check(a, withContext(Dispatchers.IO) { Social.notifications(a) })
                    Network.PeerTube -> peertube(a)
                    else -> emptySet()
                }
            }.getOrDefault(emptySet())
        }.toSet()
    }

    /** Bluesky replies among [notices] that break the rules, hidden for everyone. */
    suspend fun check(a: Account, notices: List<Notice>): Set<String> {
        if (a.network != Network.Bluesky) return emptySet()
        val replies = notices.mapNotNull { n -> n.post?.takeIf { n.kind == NoticeKind.Reply && it.authorId != a.extra && it.replyRoot?.first?.startsWith("at://${a.extra}/") == true } }
        return enforce(replies) { p ->
            val (uri, cid) = p.replyRoot!!
            PostActions.removeReply(a, p.copy(id = "bsky:$uri", nativeId = uri, cid = cid), p)
        }
    }

    private suspend fun peertube(a: Account): Set<String> {
        val me = a.handle.removePrefix("@").lowercase()
        val videos = withContext(Dispatchers.IO) { PeerTubeClient.ownVideos(a) }
        return videos.flatMap { v ->
            val comments = withContext(Dispatchers.IO) { Social.thread(v, a) }.replies.map { it.first }
                .filter { c -> c.handle.removePrefix("@").lowercase().let { h -> h != me && h != "$me@${a.host}" } } // never your own
            enforce(comments) { c -> PostActions.removeReply(a, v, c) }
        }.toSet()
    }

    /** Labels [replies], removes the rule-breakers not already removed, and remembers them. */
    private suspend fun enforce(replies: List<Post>, remove: suspend (Post) -> Boolean): Set<String> {
        val rules = rules() ?: return emptySet()
        val p = prefs()
        val done = p.getStringSet("guardRemoved", emptySet())!!
        // Trusted people and servers are never removed.
        val trust = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        val todo = replies.filter { it.id !in done && !trust.trusts(it) }
        if (todo.isEmpty()) return emptySet()
        val labelled = if (p.getBoolean("understandPosts", true)) Classify.tag(todo, p.getBoolean("understandImages", true)) else todo
        val removed = labelled.filter { rules.broken(it) != null }
            .filter { r -> runCatching { withContext(Dispatchers.IO) { remove(r) } }.getOrDefault(false) }.map { it.id }.toSet()
        if (removed.isNotEmpty()) p.edit { putStringSet("guardRemoved", (done + removed).toList().takeLast(3000).toSet()) }
        return removed
    }
}

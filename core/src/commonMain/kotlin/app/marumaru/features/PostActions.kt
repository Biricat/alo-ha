package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.net.toRequestBody
import app.marumaru.net.toMediaType
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.PollOption
import app.marumaru.model.Post
import app.marumaru.networks.private.networkName
import app.marumaru.net.Pixelfed
import app.marumaru.net.delete
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.net.unlessMissing
import app.marumaru.networks.bluesky.blueskyPost
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.lemmy.lemmyComment
import app.marumaru.networks.lemmy.lemmyPost
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrSecret
import app.marumaru.networks.private.PrivateNet
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Things you do to a post beyond like/repost: delete your own, bookmark, vote in a poll. Blocking; run on Dispatchers.IO. */
object PostActions {

    /** Your account that wrote [p], if any. */
    fun owner(p: Post, accounts: List<Account>): Account? = accounts.firstOrNull { a ->
        a.network == p.network && when (a.network) {
            Network.Bluesky -> p.authorId == a.extra
            Network.Nostr -> p.authorId == a.token
            // Usernames are unique within one private network.
            Network.Private -> p.host == a.host && p.handle.removePrefix("@").equals(a.handle.removePrefix("@"), ignoreCase = true)
            else -> {
                val h = p.handle.removePrefix("@").lowercase()
                (if ('@' in h) h else "$h@${p.host}") == a.handle.removePrefix("@").lowercase()
            }
        }
    }

    fun delete(a: Account, p: Post, renewed: Renewed) = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> delete("$h/api/v1/statuses/${Social.localId(a, p)}", t)
            Network.Bluesky -> Social.bskyDelete(a, t, p.nativeId)
            Network.Misskey -> post("$h/api/notes/delete", buildJsonObject { put("i", t); put("noteId", Social.localId(a, p)) })
            Network.Lemmy -> if (p.id.startsWith("lemmy-c:")) {
                post("$h/api/v3/comment/delete", buildJsonObject { put("comment_id", Social.localId(a, p).toInt()); put("deleted", true) }, t)
            } else {
                post("$h/api/v3/post/delete", buildJsonObject { put("post_id", Social.localId(a, p).toInt()); put("deleted", true) }, t)
            }
            Network.PeerTube -> if (p.id.startsWith("tube-c:")) delete("$h/api/v1/videos/${p.threadId}/comments/${p.nativeId}", t) else delete("$h/api/v1/videos/${p.nativeId}", t)
            Network.Loops -> Loops.delete(a.copy(token = t), p)
            Network.Hubzilla -> error("Delete it on ${a.host}.")
            Network.Private -> PrivateNet.delete(a, p)
            Network.Nostr -> kotlinx.coroutines.runBlocking { NostrSign.publish(NostrSign.event(a.nostrSecret(), 5, "", listOf(listOf("e", p.nativeId)))) }
        }
    }

    /**
     * Takes [reply] off your post [root] for everyone, where the network lets the author do that: Bluesky hides it
     * (threadgate `hiddenReplies`), PeerTube deletes comments on your own video. Elsewhere returns false.
     */
    fun removeReply(
        a: Account, root: Post, reply: Post, renewed: Renewed, checkActive: () -> Unit,
    ): Boolean = Sources.authed(a, renewed, checkActive) { t ->
        checkActive()
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> {
                val rkey = root.nativeId.substringAfterLast('/')
                val old = unlessMissing {
                    get("$h/xrpc/com.atproto.repo.getRecord?${query("repo" to a.extra.orEmpty(), "collection" to "app.bsky.feed.threadgate", "rkey" to rkey)}", t)["value"] as? kotlinx.serialization.json.JsonObject
                }
                val hidden = (old?.get("hiddenReplies").list.mapNotNull { it.str } + reply.nativeId).distinct()
                // No "allow" in a new gate means anyone can still reply; an existing gate keeps its own.
                val record = kotlinx.serialization.json.JsonObject(
                    (old ?: emptyMap()) + mapOf(
                        "\$type" to JsonPrimitive("app.bsky.feed.threadgate"),
                        "post" to JsonPrimitive(root.nativeId),
                        "createdAt" to (old?.get("createdAt") ?: JsonPrimitive(kotlin.time.Clock.System.now().toString())),
                        "hiddenReplies" to kotlinx.serialization.json.JsonArray(hidden.map { JsonPrimitive(it) }),
                    ),
                )
                checkActive()
                post("$h/xrpc/com.atproto.repo.putRecord", buildJsonObject {
                    put("repo", a.extra); put("collection", "app.bsky.feed.threadgate"); put("rkey", rkey); put("record", record)
                }, t)
                true
            }
            Network.PeerTube -> reply.id.startsWith("tube-c:") && run { delete("$h/api/v1/videos/${reply.threadId}/comments/${reply.nativeId}", t); true }
            Network.Private -> PrivateNet.removeReply(a, reply)
            else -> false
        }
    }

    val canBookmark = setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey, Network.Lemmy)

    fun setBookmarked(a: Account, p: Post, on: Boolean, renewed: Renewed): Post = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> postForm("$h/api/v1/statuses/${Social.localId(a, p)}/${if (on) "bookmark" else "unbookmark"}", token = t)
            Network.Bluesky -> if (on) {
                post("$h/xrpc/app.bsky.bookmark.createBookmark", buildJsonObject { put("uri", p.nativeId); put("cid", p.cid) }, t)
            } else {
                post("$h/xrpc/app.bsky.bookmark.deleteBookmark", buildJsonObject { put("uri", p.nativeId) }, t)
            }
            Network.Misskey -> post("$h/api/notes/favorites/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("noteId", Social.localId(a, p)) })
            Network.Lemmy -> {
                val comment = p.id.startsWith("lemmy-c:")
                send(
                    "$h/api/v3/${if (comment) "comment" else "post"}/save", "PUT",
                    buildJsonObject { put(if (comment) "comment_id" else "post_id", Social.localId(a, p).toInt()); put("save", on) }.toString()
                        .toRequestBody("application/json".toMediaType()),
                    t,
                )
            }
            else -> error("${networkName(a.network, a.host)} doesn't have bookmarks.")
        }
        p.copy(bookmarked = on)
    }

    /** Your saved posts on [a]. */
    fun bookmarks(a: Account, renewed: Renewed): List<Post> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> get("$h/api/v1/bookmarks?limit=40", t).list.map { mastodonPost(a.network, a.host, it, a.key) }
            Network.Bluesky -> get("$h/xrpc/app.bsky.bookmark.getBookmarks?limit=50", t)["bookmarks"].list.mapNotNull { b -> b["item"]?.takeIf { it["uri"] != null && it["author"] != null }?.let { blueskyPost(it, a.key) } }
            Network.Misskey -> post("$h/api/i/favorites", buildJsonObject { put("i", t); put("limit", 50) }).list.mapNotNull { f -> f["note"]?.let { misskeyPost(it, a.host, a.key) } }
            Network.Lemmy -> get("$h/api/v3/post/list?saved_only=true&limit=50", t)["posts"].list.map { lemmyPost(it, a.host, a.key) } +
                get("$h/api/v3/comment/list?saved_only=true&limit=50", t)["comments"].list.map { lemmyComment(it, a.host, a.key) }
            else -> emptyList()
        }
    }

    fun vote(a: Account, p: Post, choices: Set<Int>, renewed: Renewed): Post = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        val poll = p.poll ?: error("No poll here.")
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                // The poll id differs per server, so look the post up on yours first.
                val pollId = if (p.host == a.host) poll.id else get("$h/api/v1/statuses/${Social.localId(a, p)}", t)["poll"]["id"].str ?: error("No poll here.")
                val r = post("$h/api/v1/polls/$pollId/votes", buildJsonObject { putJsonArray("choices") { choices.forEach { add(JsonPrimitive(it.toString())) } } }, t)
                return@authed p.copy(poll = poll.copy(voted = choices, options = r["options"].list.map { PollOption(it["title"].str.orEmpty(), it["votes_count"].int) }.ifEmpty { poll.options }))
            }
            Network.Misskey -> choices.forEach { c -> post("$h/api/notes/polls/vote", buildJsonObject { put("i", t); put("noteId", Social.localId(a, p)); put("choice", c) }) }
            else -> error("${networkName(a.network, a.host)} polls can't be voted on from here.")
        }
        p.copy(poll = poll.copy(voted = choices, options = poll.options.mapIndexed { i, o -> if (i in choices) o.copy(votes = (o.votes ?: 0) + 1) else o }))
    }
}

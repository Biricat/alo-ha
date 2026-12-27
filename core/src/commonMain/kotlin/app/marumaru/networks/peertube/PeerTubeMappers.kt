package app.marumaru.networks.peertube

import app.marumaru.i18n.uiText
import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.net.bool
import app.marumaru.net.float
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.text.plainMarkdown
import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for PeerTube. `via` is the Account.key that fetched it, if any. */

// ---------------- PeerTube ----------------

fun peertubePost(host: String, v: JsonElement, via: String?): Post {
    val ch = v["channel"]
    val base = "https://$host"
    return Post(
        id = "tube:${v["url"].str ?: v["uuid"].str}",
        network = Network.PeerTube,
        author = ch["displayName"].str.orEmpty(),
        handle = "@${ch["name"].str}@${ch["host"].str}",
        avatar = ch["avatars"].list.firstOrNull()?.let { it["fileUrl"].str ?: (base + it["path"].str) },
        createdAt = time(v["publishedAt"].str),
        title = v["name"].str,
        text = plainMarkdown(v["truncatedDescription"].str ?: v["description"].str.orEmpty()),
        body = v["truncatedDescription"].str ?: v["description"].str.orEmpty(),
        format = TextFormat.Markdown,
        media = listOf(
            Media(
                url = v["url"].str.orEmpty(),
                thumb = (v["previewPath"].str ?: v["thumbnailPath"].str)?.let { base + it },
                aspect = v["aspectRatio"].float ?: (16f / 9f),
                sensitive = v["nsfw"].bool,
                video = true,
                durationSec = v["duration"].int,
            ),
        ),
        url = v["url"].str ?: "$base/w/${v["shortUUID"].str}",
        replies = v["comments"].int,
        appreciations = v["likes"].int,
        nsfw = v["nsfw"].bool,
        lang = v["language"]["id"].str?.takeIf { it != "null" },
        views = v["views"].int,
        nativeId = v["uuid"].str ?: v["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${ch["name"].str}@${ch["host"].str}",
    )
}

fun peertubeComment(c: JsonElement, host: String, via: String?): Post {
    val a = c["account"]
    return Post(
        id = "tube-c:${c["url"].str ?: c["id"].str}",
        network = Network.PeerTube,
        author = a["displayName"].str ?: a["name"].str.orEmpty(),
        handle = "@${a["name"].str}@${a["host"].str}",
        avatar = a["avatars"].list.firstOrNull()?.let { it["fileUrl"].str ?: ("https://$host" + it["path"].str) },
        createdAt = time(c["createdAt"].str),
        text = html(c["text"].str),
        body = c["text"].str.orEmpty(),
        format = TextFormat.Html,
        url = c["url"].str,
        replies = c["totalReplies"].int,
        threadId = c["videoId"].str,
        replyRoot = c["threadId"].str?.let { it to "" },
        isReply = true,
        nativeId = c["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${a["name"].str}@${a["host"].str}",
    )
}

fun peertubeChannel(ch: JsonElement, host: String, via: String?) = Person(
    network = Network.PeerTube,
    id = "${ch["name"].str}@${ch["host"].str}",
    name = ch["displayName"].str.orEmpty(),
    handle = "@${ch["name"].str}@${ch["host"].str}",
    avatar = ch["avatars"].list.firstOrNull()?.let { it["fileUrl"].str ?: ("https://$host" + it["path"].str) },
    host = host,
    bio = ch["description"].str.orEmpty(),
    followers = ch["followersCount"].int,
    via = via,
)

/** Video lists and comment trees use different resources. Numeric comment IDs belong to a
 * particular video, even when the ID happens to match an unrelated video. */
internal fun peertubeReplies(
    p: Post,
    cursor: String?,
    read: (String) -> JsonElement = { get(it) },
): Pair<List<Pair<Post, Int>>, String?> {
    val start = cursor?.toIntOrNull() ?: 0
    val videos = "https://${p.host}/api/v1/videos"
    if (!p.id.startsWith("tube-c:")) {
        val page = read("$videos/${p.nativeId}/comment-threads?count=30&start=$start&sort=-createdAt")
        val rows = page["data"].list
        val more = start + rows.size
        val next = more.takeIf { rows.isNotEmpty() && it < (page["total"].int ?: Int.MAX_VALUE) }
        return rows.filterNot { it["isDeleted"].bool || it["heldForReview"].bool }.map {
            peertubeComment(it, p.host, p.via).copy(threadId = it["videoId"].str ?: p.nativeId) to 1
        } to next?.toString()
    }

    val video = p.threadId?.takeIf { it.isNotBlank() } ?: error(uiText.missingCommentPost)
    val comment = p.nativeId.toLongOrNull() ?: error(uiText.missingCommentPost)
    val root = p.replyRoot?.first?.toLongOrNull() ?: comment
    val base = "$videos/$video"
    val replies = mutableListOf<Pair<Post, Int>>()
    val seen = mutableSetOf(p.nativeId)

    fun append(node: JsonElement, depth: Int) {
        val row = node["comment"] ?: return
        val id = row["id"].str ?: return
        if (depth > 32 || !seen.add(id) || row["isDeleted"].bool || row["heldForReview"].bool) return
        if (row["videoId"].str?.let { it != video } == true || row["threadId"].str?.let { it != root.toString() } == true) return
        val post = peertubeComment(row, p.host, p.via).copy(threadId = video, replyRoot = root.toString() to "")
        replies += post to depth
        node["children"].list.forEach { append(it, depth + 1) }
    }

    fun find(node: JsonElement, depth: Int): JsonElement? {
        if (depth > 32) return null
        val row = node["comment"]
        if (row["isDeleted"].bool || row["heldForReview"].bool) return null
        if (row["id"].str == p.nativeId) return node
        return node["children"].list.firstNotNullOfOrNull { find(it, depth + 1) }
    }

    if (cursor == null) {
        val tree = read("$base/comment-threads/$root")
        if (tree["comment"]["id"].str != root.toString()) error(uiText.missingCommentPost)
        val focus = find(tree, 0)
        if (focus != null) {
            val rows = focus["children"].list
            rows.forEach { append(it, 1) }
            val next = rows.size.takeIf { it < (focus["totalChildren"].int ?: 0) }
            return replies to next?.toString()
        }
        if (root == comment) error(uiText.missingCommentPost)
    }
    // Recent servers may truncate the tree. Fetch only the focused comment's direct page.
    val page = read("$base/comments/$comment/replies?start=$start&count=30")
    val rows = page["data"].list
    rows.forEach { append(it, 1) }
    val next = (start + rows.size).takeIf { rows.isNotEmpty() && it < (page["total"].int ?: 0) }
    return replies to next?.toString()
}

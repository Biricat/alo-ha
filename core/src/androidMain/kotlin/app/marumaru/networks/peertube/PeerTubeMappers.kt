package app.marumaru.networks.peertube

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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

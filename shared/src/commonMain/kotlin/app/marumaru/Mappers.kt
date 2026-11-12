package app.marumaru

import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for every network. `via` is the Account.key that fetched it, if any. */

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

// ---------------- Nostr ----------------

private val imageUrl = Regex("""https?://\S+\.(?:jpe?g|png|gif|webp)(?:\?\S*)?""", RegexOption.IGNORE_CASE)

/** Kind-0 profile JSON for each pubkey that has one. */
suspend fun nostrProfiles(pubkeys: Collection<String>): Map<String, JsonElement?> =
    if (pubkeys.isEmpty()) emptyMap() else nostrQuery("""{"kinds":[0],"authors":${jsonList(pubkeys)}}""")
        .associate { it["pubkey"].str.orEmpty() to runCatching { json.parseToJsonElement(it["content"].str.orEmpty()) }.getOrNull() }

fun nostrPost(e: JsonElement, profile: JsonElement?, via: String?): Post {
    val pk = e["pubkey"].str.orEmpty()
    val content = e["content"].str.orEmpty()
    val tags = e["tags"].list
    return Post(
        id = "nostr:${e["id"].str}",
        network = Network.Nostr,
        author = profile["display_name"].str?.ifBlank { null } ?: profile["name"].str ?: pk.take(8),
        handle = profile["nip05"].str ?: "${pk.take(12)}…",
        avatar = profile["picture"].str,
        createdAt = Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0),
        text = imageUrl.replace(content, "").trim(),
        cw = tags.firstOrNull { it[0].str == "content-warning" }?.let { it[1].str ?: "Content warning" },
        // NIP-36: the author marked it sensitive.
        nsfw = tags.any { it[0].str == "content-warning" },
        media = imageUrl.findAll(content).map { Media(it.value, it.value, null) }.toList(),
        url = "https://njump.me/${e["id"].str}",
        isReply = tags.any { it[0].str == "e" },
        replyRoot = tags.firstOrNull { it[0].str == "e" && it[3].str == "root" }?.let { (it[1].str ?: "") to "" },
        nativeId = e["id"].str.orEmpty(),
        host = "relays",
        via = via,
        authorId = pk,
    )
}

fun nostrPerson(pk: String, profile: JsonElement?) = Person(
    network = Network.Nostr,
    id = pk,
    name = profile["display_name"].str?.ifBlank { null } ?: profile["name"].str ?: pk.take(8),
    handle = profile["nip05"].str ?: "${pk.take(12)}…",
    avatar = profile["picture"].str,
    host = "relays",
    bio = profile["about"].str.orEmpty(),
)

/**
 * Notes matching [filter], with their authors' profiles. With [skipBots], notes from keys with no
 * profile and notes whose content is a JSON payload (presence pings and the like) are dropped;
 * the public firehose is mostly those.
 */
suspend fun nostrFeed(filter: String, via: String? = null, skipBots: Boolean = false): List<Post> {
    val notes = nostrQuery(filter)
    val profiles = nostrProfiles(notes.mapNotNull { it["pubkey"].str }.toSet())
    return notes
        .filterNot { skipBots && (profiles[it["pubkey"].str] == null || it["content"].str.orEmpty().trim().let { c -> c.startsWith("{") && c.endsWith("}") }) }
        .map { nostrPost(it, profiles[it["pubkey"].str], via) }
}

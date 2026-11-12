package app.marumaru

import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for every network. `via` is the Account.key that fetched it, if any. */

// ---------------- Misskey (and forks: Sharkey, Firefish, Iceshrimp, ...) ----------------

fun misskeyPost(outer: JsonElement, host: String, via: String?): Post {
    val pureRenote = outer["text"] == null && outer["renote"] != null
    val n = if (pureRenote) outer["renote"] else outer
    val u = n["user"]
    val userHost = u["host"].str ?: host
    return Post(
        id = "misskey:${n["uri"].str ?: "$host/${n["id"].str}"}",
        network = Network.Misskey,
        author = u["name"].str?.ifBlank { null } ?: u["username"].str.orEmpty(),
        handle = "@${u["username"].str}@$userHost",
        avatar = u["avatarUrl"].str,
        createdAt = time(n["createdAt"].str),
        text = plainMarkdown(n["text"].str.orEmpty()),
        body = n["text"].str.orEmpty(),
        format = TextFormat.Markdown, // MFM is Markdown plus $[effects] and a few tags; RichText handles both
        cw = n["cw"].str?.ifBlank { null },
        media = n["files"].list.map { f ->
            val w = f["properties"]["width"].float
            val h = f["properties"]["height"].float
            Media(
                url = f["url"].str.orEmpty(),
                thumb = f["thumbnailUrl"].str,
                aspect = if (w != null && h != null && h > 0) w / h else null,
                sensitive = f["isSensitive"].bool,
                video = f["type"].str?.startsWith("video") == true,
                alt = f["comment"].str,
            )
        },
        url = n["url"].str ?: n["uri"].str ?: "https://$host/notes/${n["id"].str}",
        replies = n["repliesCount"].int,
        forwards = n["renoteCount"].int,
        appreciations = n["reactionCount"].int,
        repostBy = if (pureRenote) outer["user"].let { it["name"].str?.ifBlank { null } ?: it["username"].str } else null,
        repostByHandle = if (pureRenote) outer["user"].let { u -> "@${u["username"].str}" + (u["host"].str?.let { "@$it" } ?: "") } else null,
        isReply = n["replyId"] != null,
        replyingTo = n["reply"]["user"]?.let { ru -> "@${ru["username"].str}" + (ru["host"].str?.let { "@$it" } ?: "") },
        nativeId = n["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = u["id"].str.orEmpty(),
        liked = n["myReaction"] != null,
        reactions = (n["reactions"] as? kotlinx.serialization.json.JsonObject).orEmpty().mapNotNull { (key, count) ->
            val c = count.int ?: return@mapNotNull null
            val custom = Regex("""^:([^@:]+)@([^:]+):$""").find(key)
            val url = custom?.let { m ->
                val (name, server) = m.destructured
                if (server == ".") "https://$host/emoji/$name.webp" else n["reactionEmojis"]["$name@$server"].str
            }
            Reaction(key, c, url, n["myReaction"].str == key)
        }.sortedByDescending { it.count },
        // A renote with its own text is a quote.
        quoted = if (!pureRenote) n["renote"]?.let { misskeyPost(it, host, via).copy(quoted = null) } else null,
        poll = n["poll"]?.let { pl ->
            val choices = pl["choices"].list
            Poll(
                id = n["id"].str.orEmpty(),
                options = choices.map { PollOption(it["text"].str.orEmpty(), it["votes"].int) },
                multiple = pl["multiple"].bool,
                expiresAt = pl["expiresAt"].str?.let(::time),
                voted = choices.indices.filter { choices[it]["isVoted"].bool }.toSet(),
            )
        },
    )
}

fun misskeyPerson(u: JsonElement, host: String, via: String?) = Person(
    network = Network.Misskey,
    id = u["id"].str.orEmpty(),
    name = u["name"].str?.ifBlank { null } ?: u["username"].str.orEmpty(),
    handle = "@${u["username"].str}@${u["host"].str ?: host}",
    avatar = u["avatarUrl"].str,
    host = host,
    bio = u["description"].str.orEmpty(),
    bioBody = u["description"].str.orEmpty(),
    bioFormat = TextFormat.Markdown,
    // Counts someone keeps private come back as 0; show nothing rather than "0 followers".
    followers = u["followersCount"].int.takeIf { (u["followersVisibility"].str ?: u["ffVisibility"].str ?: "public") == "public" },
    following = u["followingCount"].int.takeIf { (u["followingVisibility"].str ?: u["ffVisibility"].str ?: "public") == "public" },
    posts = u["notesCount"].int,
    isFollowing = if (via != null && u["isFollowing"] != null) u["isFollowing"].bool else null,
    via = via,
)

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

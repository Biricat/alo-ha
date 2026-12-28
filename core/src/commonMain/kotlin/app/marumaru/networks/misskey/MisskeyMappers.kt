package app.marumaru.networks.misskey

import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Poll
import app.marumaru.model.PollOption
import app.marumaru.model.Post
import app.marumaru.model.Reaction
import app.marumaru.model.TextFormat
import app.marumaru.net.bool
import app.marumaru.net.float
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.text.plainMarkdown
import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for Misskey and its forks. `via` is the Account.key that fetched it, if any. */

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
                blurHash = f["blurhash"].str?.takeIf { it.length in 6..166 },
            )
        },
        publicUri = (n["uri"].str ?: n["id"].str?.let { "https://$host/notes/$it" })?.takeIf {
            n["visibility"].str == "public" && n["localOnly"].bool != true && outer["renoteId"] == null && outer["renote"] == null
        },
        url = n["url"].str ?: n["uri"].str ?: "https://$host/notes/${n["id"].str}",
        replies = n["repliesCount"].int,
        forwards = n["renoteCount"].int,
        appreciations = n["reactionCount"].int,
        repostBy = if (pureRenote) outer["user"].let { it["name"].str?.ifBlank { null } ?: it["username"].str } else null,
        repostByHandle = if (pureRenote) outer["user"].let { u -> "@${u["username"].str}" + (u["host"].str?.let { "@$it" } ?: "") } else null,
        visibility = n["visibility"].str,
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

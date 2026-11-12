package app.marumaru

import kotlin.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for every network. `via` is the Account.key that fetched it, if any. */

// ---------------- Mastodon API (Mastodon, Pixelfed, GoToSocial, Akkoma, ...) ----------------

internal fun mastodonPost(n: Network, host: String, outer: JsonElement, via: String?): Post {
    val boost = outer["reblog"]
    val s = boost ?: outer
    val a = s["account"]
    return Post(
        id = "${n.name}:${s["uri"].str ?: "$host/${s["id"].str}"}",
        network = n,
        author = a["display_name"].str?.ifBlank { null } ?: a["username"].str.orEmpty(),
        handle = "@" + a["acct"].str.orEmpty(),
        avatar = a["avatar"].str,
        createdAt = time(s["created_at"].str),
        text = html(s["content"].str),
        body = s["content"].str.orEmpty(),
        format = TextFormat.Html,
        emojis = (s["emojis"].list + a["emojis"].list).mapNotNull { e -> e["shortcode"].str?.let { it to (e["url"].str ?: return@mapNotNull null) } }.toMap(),
        cw = s["spoiler_text"].str?.ifBlank { null },
        // The author marked it sensitive: the whole post, not just its pictures (a warning alone is left to the CW setting).
        nsfw = s["sensitive"].bool && s["spoiler_text"].str.isNullOrBlank(),
        media = s["media_attachments"].list.map { m ->
            Media(
                url = m["url"].str ?: m["remote_url"].str.orEmpty(),
                thumb = m["preview_url"].str,
                aspect = m["meta"]["original"]["aspect"].float,
                sensitive = s["sensitive"].bool,
                video = m["type"].str in setOf("video", "gifv"),
                durationSec = m["meta"]["original"]["duration"].float?.toInt(),
                alt = m["description"].str,
            )
        },
        url = s["url"].str ?: s["uri"].str,
        replies = (s["replies_count"] ?: s["reply_count"]).int,
        forwards = s["reblogs_count"].int,
        appreciations = s["favourites_count"].int,
        repostBy = if (boost != null) outer["account"].let { it["display_name"].str?.ifBlank { null } ?: it["username"].str } else null,
        repostByHandle = if (boost != null) outer["account"]["acct"].str?.let { "@$it" } else null,
        isReply = s["in_reply_to_id"] != null,
        replyingTo = s["in_reply_to_account_id"].str?.let { id ->
            s["mentions"].list.firstOrNull { it["id"].str == id }?.get("acct").str?.let { "@$it" }
                ?: if (id == a["id"].str) "@" + a["acct"].str.orEmpty() else null
        },
        nativeId = s["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = a["id"].str.orEmpty(),
        liked = s["favourited"].bool,
        reposted = s["reblogged"].bool,
        bookmarked = s["bookmarked"].bool,
        lang = s["language"].str,
        card = s["card"]?.takeIf { s["media_attachments"].list.isEmpty() && it["url"] != null }?.let { c ->
            LinkCard(c["url"].str.orEmpty(), c["title"].str.orEmpty(), c["description"].str.orEmpty(), c["image"].str)
        },
        // Mastodon 4.5 nests the quoted status under quote.quoted_status; Akkoma/Fedibird put it under quote directly.
        quoted = (s["quote"]["quoted_status"] ?: s["quote"]?.takeIf { it["content"] != null })
            ?.let { mastodonPost(n, host, it, via).copy(quoted = null) },
        poll = s["poll"]?.let { pl ->
            Poll(
                id = pl["id"].str.orEmpty(),
                options = pl["options"].list.map { PollOption(it["title"].str.orEmpty(), it["votes_count"].int) },
                multiple = pl["multiple"].bool,
                expiresAt = pl["expires_at"].str?.let(::time),
                voted = pl["own_votes"].list.mapNotNull { it.int }.toSet(),
                voters = pl["voters_count"].int ?: pl["votes_count"].int,
            )
        },
    )
}

internal fun mastodonPerson(n: Network, host: String, a: JsonElement, via: String?) = Person(
    network = n,
    id = a["id"].str.orEmpty(),
    name = a["display_name"].str?.ifBlank { null } ?: a["username"].str.orEmpty(),
    handle = "@" + a["acct"].str.orEmpty(),
    avatar = a["avatar"].str,
    host = host,
    bio = html(a["note"].str),
    bioBody = a["note"].str.orEmpty(),
    bioFormat = TextFormat.Html,
    emojis = a["emojis"].list.mapNotNull { e -> e["shortcode"].str?.let { it to (e["url"].str ?: return@mapNotNull null) } }.toMap(),
    followers = a["followers_count"].int,
    following = a["following_count"].int,
    posts = a["statuses_count"].int,
    via = via,
)

// ---------------- Bluesky ----------------

internal fun blueskyPost(item: JsonElement, via: String?): Post {
    val p = item["post"] ?: item // feed items wrap the post; thread nodes and search results don't
    val a = p["author"]
    val r = p["record"]
    val embed = p["embed"].let { e -> if (e["\$type"].str?.contains("recordWithMedia") == true) e["media"] else e }
    val sensitive = p["labels"].list.any { it["val"].str in setOf("porn", "sexual", "nudity", "graphic-media") }
    val media = when {
        embed["images"] != null -> embed["images"].list.map {
            Media(it["fullsize"].str.orEmpty(), it["thumb"].str, ratio(it["aspectRatio"]), sensitive, alt = it["alt"].str)
        }
        embed["playlist"] != null -> listOf(Media(embed["playlist"].str.orEmpty(), embed["thumbnail"].str, ratio(embed["aspectRatio"]), sensitive, video = true))
        tenorGif(embed["external"]["uri"].str) != null -> listOf(tenorGif(embed["external"]["uri"].str)!!.copy(sensitive = sensitive))
        else -> emptyList()
    }
    val handle = a["handle"].str.orEmpty()
    val root = r["reply"]["root"]
    return Post(
        id = "bsky:${p["uri"].str}",
        network = Network.Bluesky,
        author = a["displayName"].str?.ifBlank { null } ?: handle,
        handle = "@$handle",
        avatar = a["avatar"].str,
        createdAt = time(r["createdAt"].str),
        text = r["text"].str.orEmpty(),
        links = blueskyFacets(r["text"].str.orEmpty(), r["facets"]),
        media = media,
        url = "https://bsky.app/profile/$handle/post/${p["uri"].str?.substringAfterLast('/')}",
        replies = p["replyCount"].int,
        forwards = p["repostCount"].int,
        appreciations = p["likeCount"].int,
        repostBy = item["reason"]["by"].let { it["displayName"].str?.ifBlank { null } ?: it["handle"].str },
        repostByHandle = item["reason"]["by"]["handle"].str?.let { "@$it" },
        isReply = r["reply"] != null,
        replyingTo = item["reply"]["parent"]["author"]["handle"].str?.let { "@$it" },
        // Feeds send the replied-to post (a deleted or blocked one has no record to show).
        parent = item["reply"]["parent"].takeIf { it["record"] != null }?.let { blueskyPost(it, via) },
        nativeId = p["uri"].str.orEmpty(),
        host = "bsky.app",
        via = via,
        authorId = a["did"].str.orEmpty(),
        cid = p["cid"].str,
        replyRoot = root?.let { (it["uri"].str ?: "") to (it["cid"].str ?: "") },
        nsfw = sensitive,
        liked = p["viewer"]["like"] != null,
        likeRef = p["viewer"]["like"].str,
        reposted = p["viewer"]["repost"] != null,
        bookmarked = p["viewer"]["bookmarked"].bool,
        repostRef = p["viewer"]["repost"].str,
        quoted = blueskyQuote(p["embed"], via),
        card = embed["external"]?.takeIf { media.isEmpty() }?.let { e -> LinkCard(e["uri"].str.orEmpty(), e["title"].str.orEmpty(), e["description"].str.orEmpty(), e["thumb"].str) },
        lang = r["langs"][0].str,
    )
}

/** Bluesky's GIF picker posts Tenor links (`…/name.gif?hh=280&ww=498`); they're shown as the GIF itself, not a link card. */
internal fun tenorGif(uri: String?): Media? {
    val u = uri?.toHttpUrlOrNull() ?: return null
    // Bluesky's GIF picker links Tenor or Klipy; both size the picture in ww/hh.
    if (u.host !in setOf("media.tenor.com", "static.klipy.com") || !u.encodedPath.endsWith(".gif")) return null
    val w = u.queryParameter("ww")?.toFloatOrNull()
    val h = u.queryParameter("hh")?.toFloatOrNull()
    return Media(uri, uri, if (w != null && h != null && h > 0) w / h else null, alt = u.encodedPath.substringAfterLast('/').removeSuffix(".gif").replace('-', ' '))
}

/** The post a Bluesky post quotes (record or record-with-media embed), shaped like a normal post view. */
internal fun blueskyQuote(embed: JsonElement?, via: String?): Post? {
    val rec = when (embed["\$type"].str) {
        "app.bsky.embed.record#view" -> embed["record"]
        "app.bsky.embed.recordWithMedia#view" -> embed["record"]["record"]
        else -> null
    } ?: return null
    if (rec["\$type"].str != "app.bsky.embed.record#viewRecord") return null // deleted, blocked, or a feed/list card
    val view = kotlinx.serialization.json.buildJsonObject {
        rec["uri"]?.let { put("uri", it) }
        rec["cid"]?.let { put("cid", it) }
        rec["author"]?.let { put("author", it) }
        rec["value"]?.let { put("record", it) }
        rec["embeds"][0]?.let { put("embed", it) }
        listOf("likeCount", "replyCount", "repostCount").forEach { k -> rec[k]?.let { put(k, it) } }
    }
    return blueskyPost(view, via).copy(quoted = null)
}

/** Bluesky marks links, mentions and tags as UTF-8 byte ranges; convert them to string indices. */
internal fun blueskyFacets(text: String, facets: JsonElement?): List<LinkSpan> {
    val bytes = text.toByteArray(Charsets.UTF_8)
    fun index(byte: Int) = String(bytes, 0, byte.coerceIn(0, bytes.size), Charsets.UTF_8).length
    return facets.list.mapNotNull { f ->
        val start = f["index"]["byteStart"].int ?: return@mapNotNull null
        val end = f["index"]["byteEnd"].int ?: return@mapNotNull null
        val feature = f["features"][0]
        val url = when (feature["\$type"].str) {
            "app.bsky.richtext.facet#link" -> feature["uri"].str
            "app.bsky.richtext.facet#mention" -> feature["did"].str?.let { "https://bsky.app/profile/$it" }
            "app.bsky.richtext.facet#tag" -> feature["tag"].str?.let { "https://bsky.app/hashtag/${enc(it)}" }
            else -> null
        } ?: return@mapNotNull null
        LinkSpan(index(start), index(end), url)
    }
}

internal fun blueskyPerson(a: JsonElement, via: String?) = Person(
    network = Network.Bluesky,
    id = a["did"].str.orEmpty(),
    name = a["displayName"].str?.ifBlank { null } ?: a["handle"].str.orEmpty(),
    handle = "@" + a["handle"].str.orEmpty(),
    avatar = a["avatar"].str,
    host = "bsky.app",
    bio = a["description"].str.orEmpty(),
    followers = a["followersCount"].int,
    following = a["followsCount"].int,
    posts = a["postsCount"].int,
    isFollowing = if (via != null) a["viewer"]["following"] != null else null,
    followRef = a["viewer"]["following"].str,
    via = via,
)

// ---------------- Misskey (and forks: Sharkey, Firefish, Iceshrimp, ...) ----------------

internal fun misskeyPost(outer: JsonElement, host: String, via: String?): Post {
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

internal fun misskeyPerson(u: JsonElement, host: String, via: String?) = Person(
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

// ---------------- Lemmy ----------------

private val imageExt = Regex("""\.(jpe?g|png|gif|webp|avif)$""", RegexOption.IGNORE_CASE)

internal fun lemmyPost(pv: JsonElement, host: String, via: String?): Post {
    val p = pv["post"]
    val c = pv["creator"]
    val community = pv["community"]
    val thumb = p["thumbnail_url"].str
    val creatorHost = cleanHost(c["actor_id"].str.orEmpty())
    val title = p["name"].str.orEmpty()
    val link = p["url"].str
    val linkIsImage = link != null && imageExt.containsMatchIn(link.substringBefore('?'))
    // Many link posts repeat the title as the first line of the body; drop the repeat.
    val body = p["body"].str.orEmpty().trim().let { b -> if (title.isNotEmpty() && b.startsWith(title)) b.removePrefix(title).trimStart() else b }
    val nsfw = p["nsfw"].bool
    return Post(
        id = "lemmy:${p["ap_id"].str}",
        network = Network.Lemmy,
        author = c["display_name"].str ?: c["name"].str.orEmpty(),
        handle = "@${c["name"].str}@$creatorHost",
        avatar = c["avatar"].str,
        createdAt = time(p["published"].str),
        title = title,
        // A link post that isn't an image shows its link; an image post shows the image instead.
        text = plainMarkdown(body).ifBlank { if (linkIsImage) "" else link.orEmpty() },
        body = body.ifBlank { if (linkIsImage) "" else link.orEmpty() },
        format = TextFormat.Markdown,
        // A link post's thumbnail is the linked page's picture: it belongs on the link's card, not as a photo too.
        media = (listOfNotNull(if (linkIsImage) Media(link!!, thumb ?: link, null, nsfw) else thumb?.takeIf { link == null }?.let { Media(it, it, null, nsfw) }) +
            markdownImages(body).map { Media(it, it, null, nsfw) }).distinctBy { it.url },
        card = link?.takeIf { !linkIsImage }?.let { LinkCard(it, p["embed_title"].str ?: title, p["embed_description"].str.orEmpty(), thumb) },
        url = p["ap_id"].str,
        replies = pv["counts"]["comments"].int,
        appreciations = pv["counts"]["score"].int,
        upvotes = pv["counts"]["upvotes"].int,
        downvotes = pv["counts"]["downvotes"].int,
        disliked = pv["my_vote"].int == -1,
        community = "c/${community["name"].str}@${cleanHost(community["actor_id"].str.orEmpty())}",
        nsfw = nsfw || community["nsfw"].bool,
        nativeId = p["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${c["name"].str}@$creatorHost",
        liked = pv["my_vote"].int == 1,
        bookmarked = pv["saved"].bool,
        locked = p["locked"].bool,
        featured = p["featured_community"].bool,
    )
}

/** A Lemmy comment shown as a reply in a thread. */
internal fun lemmyComment(cv: JsonElement, host: String, via: String?): Post {
    val c = cv["comment"]
    val u = cv["creator"]
    val creatorHost = cleanHost(u["actor_id"].str.orEmpty())
    return Post(
        id = "lemmy-c:${c["ap_id"].str}",
        network = Network.Lemmy,
        author = u["display_name"].str ?: u["name"].str.orEmpty(),
        handle = "@${u["name"].str}@$creatorHost",
        avatar = u["avatar"].str,
        createdAt = time(c["published"].str),
        text = plainMarkdown(c["content"].str.orEmpty()),
        body = c["content"].str.orEmpty(),
        format = TextFormat.Markdown,
        media = markdownImages(c["content"].str.orEmpty()).map { Media(it, it, null) },
        url = c["ap_id"].str,
        replies = cv["counts"]["child_count"].int,
        appreciations = cv["counts"]["score"].int,
        upvotes = cv["counts"]["upvotes"].int,
        downvotes = cv["counts"]["downvotes"].int,
        disliked = cv["my_vote"].int == -1,
        isReply = true,
        nativeId = c["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${u["name"].str}@$creatorHost",
        liked = cv["my_vote"].int == 1,
        bookmarked = cv["saved"].bool,
        threadId = c["post_id"].str,
    )
}

internal fun lemmyPerson(pv: JsonElement?, host: String, via: String?): Person {
    val p = pv["person"]
    val h = cleanHost(p["actor_id"].str.orEmpty())
    return Person(
        network = Network.Lemmy,
        id = "${p["name"].str}@$h",
        name = p["display_name"].str ?: p["name"].str.orEmpty(),
        handle = "@${p["name"].str}@$h",
        avatar = p["avatar"].str,
        host = host,
        bio = p["bio"].str.orEmpty(),
        posts = pv["counts"]["post_count"].int,
        via = via,
    )
}

// ---------------- PeerTube ----------------

internal fun peertubePost(host: String, v: JsonElement, via: String?): Post {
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

internal fun peertubeComment(c: JsonElement, host: String, via: String?): Post {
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

internal fun peertubeChannel(ch: JsonElement, host: String, via: String?) = Person(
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
internal suspend fun nostrProfiles(pubkeys: Collection<String>): Map<String, JsonElement?> =
    if (pubkeys.isEmpty()) emptyMap() else nostrQuery("""{"kinds":[0],"authors":${jsonList(pubkeys)}}""")
        .associate { it["pubkey"].str.orEmpty() to runCatching { json.parseToJsonElement(it["content"].str.orEmpty()) }.getOrNull() }

internal fun nostrPost(e: JsonElement, profile: JsonElement?, via: String?): Post {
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

internal fun nostrPerson(pk: String, profile: JsonElement?) = Person(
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
internal suspend fun nostrFeed(filter: String, via: String? = null, skipBots: Boolean = false): List<Post> {
    val notes = nostrQuery(filter)
    val profiles = nostrProfiles(notes.mapNotNull { it["pubkey"].str }.toSet())
    return notes
        .filterNot { skipBots && (profiles[it["pubkey"].str] == null || it["content"].str.orEmpty().trim().let { c -> c.startsWith("{") && c.endsWith("}") }) }
        .map { nostrPost(it, profiles[it["pubkey"].str], via) }
}

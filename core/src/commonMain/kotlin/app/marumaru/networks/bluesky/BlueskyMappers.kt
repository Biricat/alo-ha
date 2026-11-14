package app.marumaru

import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// ---------------- Bluesky (AT Protocol) ----------------

fun blueskyPost(item: JsonElement, via: String?): Post {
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
fun tenorGif(uri: String?): Media? {
    val u = uri?.let { runCatching { io.ktor.http.Url(it) }.getOrNull() } ?: return null
    // Bluesky's GIF picker links Tenor or Klipy; both size the picture in ww/hh.
    if (u.host !in setOf("media.tenor.com", "static.klipy.com") || !u.encodedPath.endsWith(".gif")) return null
    val w = u.parameters["ww"]?.toFloatOrNull()
    val h = u.parameters["hh"]?.toFloatOrNull()
    return Media(uri, uri, if (w != null && h != null && h > 0) w / h else null, alt = u.encodedPath.substringAfterLast('/').removeSuffix(".gif").replace('-', ' '))
}

/** The post a Bluesky post quotes (record or record-with-media embed), shaped like a normal post view. */
fun blueskyQuote(embed: JsonElement?, via: String?): Post? {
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
fun blueskyFacets(text: String, facets: JsonElement?): List<LinkSpan> {
    val bytes = text.encodeToByteArray()
    fun index(byte: Int) = bytes.decodeToString(0, byte.coerceIn(0, bytes.size)).length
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

fun blueskyPerson(a: JsonElement, via: String?) = Person(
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

/**
 * Bluesky only links what the post marks: URLs, @mentions (resolved to DIDs) and #tags, as UTF-8 byte ranges.
 * [resolve] turns a handle into a DID; mentions it can't resolve stay plain text.
 */
private val mention = Regex("""(?<=^|\s)@([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+)""")

/** The handles [text] mentions, to resolve before [bskyFacets]. */
fun bskyMentions(text: String) = mention.findAll(text).map { it.groupValues[1].trimEnd('.') }.distinct().toList()

fun bskyFacets(text: String, resolve: (String) -> String?): kotlinx.serialization.json.JsonArray {
    fun bytes(i: Int) = text.substring(0, i).encodeToByteArray().size
    fun facet(start: Int, end: Int, feature: JsonObject) = buildJsonObject {
        putJsonObject("index") { put("byteStart", bytes(start)); put("byteEnd", bytes(end)) }
        putJsonArray("features") { add(feature) }
    }
    return buildJsonArray {
        urlInText.findAll(text).forEach { m ->
            val url = m.value.trimEnd('.', ',', ')', '!', '?', ';', ':', '"', '\'')
            add(facet(m.range.first, m.range.first + url.length, buildJsonObject { put("\$type", "app.bsky.richtext.facet#link"); put("uri", url) }))
        }
        mention.findAll(text).forEach { m ->
            val handle = m.groupValues[1].trimEnd('.')
            resolve(handle)?.let { did -> add(facet(m.range.first, m.range.first + 1 + handle.length, buildJsonObject { put("\$type", "app.bsky.richtext.facet#mention"); put("did", did) })) }
        }
        hashtag.findAll(text).forEach { m ->
            add(facet(m.range.first, m.range.last + 1, buildJsonObject { put("\$type", "app.bsky.richtext.facet#tag"); put("tag", m.groupValues[1]) }))
        }
    }
}

// Compiled once, not on every call.
private val urlInText = Regex("""https?://[^\s]+""")
private val hashtag = Regex("""(?<=^|\s)#([\p{L}\p{N}_]+)""")

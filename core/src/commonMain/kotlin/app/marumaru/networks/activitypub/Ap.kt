package app.marumaru.networks.activitypub

import kotlinx.coroutines.IO
import app.marumaru.net.execute
import app.marumaru.net.Request
import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.platform.interruptible
import app.marumaru.platform.urlHost
import app.marumaru.config.AppConfig
import app.marumaru.model.Showcase
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.net.Page
import app.marumaru.net.bool
import app.marumaru.net.call
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.ratio
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.hubzilla.Hubzilla
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Public ActivityPub, read without an account: group actors (Friendica groups, Hubzilla forums) and their outboxes,
 * which servers serve to anyone. Blocking unless suspend; run on Dispatchers.IO.
 */
object Ap {
    fun fetch(url: String): JsonElement = call(Request.Builder().url(url).header("Accept", "application/activity+json"), null)

    /** Actors seen recently (authors in an outbox write many of its posts), so each is asked for once. */
    private val actors = ConcurrentHashMap<String, JsonElement>()

    fun actor(url: String): JsonElement = actors[url] ?: fetch(url).also { if (actors.size > AppConfig.ACTORS_KEEP) actors.clear(); actors[url] = it }

    fun host(url: String) = urlHost(url).orEmpty()

    /** A link in any of ActivityPub's shapes: a string, a Link or Image object, or a list of them. */
    fun href(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.str
        is JsonArray -> e.firstNotNullOfOrNull { href(it) }
        is JsonObject -> href(e["href"] ?: e["url"])
        else -> null
    }

    private fun idOf(e: JsonElement?): String? = (e as? JsonArray)?.firstNotNullOfOrNull { idOf(it) } ?: e.str ?: e["id"].str

    fun handle(a: JsonElement?, url: String) = "@${a["preferredUsername"].str ?: url.trimEnd('/').substringAfterLast('/')}@${host(url)}"

    /** A group (or any actor) as something to browse, join and pin. */
    fun group(url: String, n: Network): Showcase {
        val a = actor(url)
        val handle = handle(a, url)
        return Showcase(n, "group", url, host(url), a["name"].str?.ifBlank { null } ?: handle.removePrefix("@").substringBefore('@'), handle, href(a["icon"]), handle.removePrefix("@"),
            locked = a["manuallyApprovesFollowers"].bool)
    }

    /**
     * One page of [actorUrl]'s outbox: the posts it wrote or shared (a group shares its members' posts), newest first.
     * Shared posts that come as bare links are fetched, all at once; ones that don't answer in 8 s are left out.
     */
    suspend fun outbox(actorUrl: String, n: Network, cursor: String?, topOnly: Boolean = true): Page = coroutineScope {
        var url = cursor ?: actor(actorUrl)["outbox"].str ?: error("This group doesn't share its posts publicly.")
        var page = fetch(url)
        // The collection may only point at its first page, or (Friendica) hold no items until asked for a page.
        page["first"]?.let { f -> page = idOf(f)?.takeIf { f is JsonPrimitive }?.let { u -> url = u; fetch(u) } ?: f }
        if (page["orderedItems"] == null && page["items"] == null && cursor == null && (page["totalItems"].int ?: 1) > 0) {
            url = "$url${if ('?' in url) '&' else '?'}page=1"
            page = fetch(url)
        }
        val items = (page["orderedItems"] ?: page["items"]).list
        val posts = items.map { act ->
            async(Dispatchers.IO) { withTimeoutOrNull(AppConfig.FORUM_TIMEOUT_MS) { interruptible { runCatching { post(act, n) }.getOrNull() } } }
        }.awaitAll().filterNotNull().filter { !topOnly || !it.isReply }.distinctBy { it.id }
            // In a group's feed each post shows the group it was posted in.
            .let { list -> if (actor(actorUrl)["type"].str != "Group") list else handle(actor(actorUrl), actorUrl).removePrefix("@").let { g -> list.map { it.copy(community = g, groupUrl = actorUrl) } } }
        // Some servers (Friendica) number their pages without saying which comes next.
        val next = idOf(page["next"]) ?: Regex("""([?&]page=)(\d+)""").find(url)?.takeIf { items.isNotEmpty() }
            ?.let { m -> url.replaceRange(m.range, m.groupValues[1] + (m.groupValues[2].toInt() + 1)) }
        Page(posts, next?.takeIf { it != cursor })
    }

    private val postTypes = setOf("Note", "Article", "Page", "Question", "Event", "Video", "Image")

    /** A Create or Announce from an outbox (or a bare object) as a post; null for likes, follows and the like. */
    fun post(act: JsonElement, n: Network): Post? {
        var o: JsonElement? = when (act["type"].str) {
            "Create", "Announce" -> act["object"]
            in postTypes -> act
            else -> return null
        }
        if (o is JsonPrimitive) o = fetch(o.str ?: return null)
        // Lemmy-style groups announce the whole Create.
        if (o["type"].str == "Create") o = o["object"].let { if (it is JsonPrimitive) fetch(it.str ?: return null) else it }
        if (o["type"].str !in postTypes) return null
        val id = o["id"].str ?: return null
        val authorUrl = idOf(o["attributedTo"]) ?: idOf(act["actor"]) ?: return null
        val a = runCatching { actor(authorUrl) }.getOrNull()
        val handle = handle(a, authorUrl)
        val content = o["content"].str.orEmpty()
        val cw = o["summary"].str?.let(::html)?.ifBlank { null }
        val sensitive = o["sensitive"].bool
        return Post(
            id = "${n.name}:$id",
            network = n,
            author = a["name"].str?.ifBlank { null } ?: handle.removePrefix("@").substringBefore('@'),
            handle = handle,
            avatar = href(a["icon"]),
            createdAt = time(o["published"].str),
            text = html(content),
            body = content,
            format = TextFormat.Html,
            title = o["name"].str?.takeIf { o["type"].str in setOf("Article", "Page", "Event", "Video") },
            cw = cw,
            nsfw = sensitive && cw == null,
            media = o["attachment"].list.mapNotNull { m ->
                val u = href(m["url"]) ?: return@mapNotNull null
                val type = m["mediaType"].str.orEmpty()
                val video = type.startsWith("video") || m["type"].str == "Video"
                if (!video && !type.startsWith("image") && m["type"].str != "Image") return@mapNotNull null
                Media(u, null, ratio(m), sensitive, video = video, alt = m["name"].str)
            },
            // The object's id is what other servers look it up by (to like or reply from your account), and opens in a browser.
            url = id,
            replies = o["replies"]["totalItems"].int,
            isReply = o["inReplyTo"] != null,
            nativeId = id,
            host = host(id),
            authorId = authorUrl,
            lang = (o["contentMap"] as? JsonObject)?.keys?.firstOrNull(),
        )
    }

    /**
     * A Friendica group's posts. Its outbox lists only what the group wrote itself; what members post there is in its
     * public Atom feed (the latest few dozen, no older pages). Both, newest first.
     */
    suspend fun friendicaGroup(actorUrl: String): Page = coroutineScope {
        val own = async(Dispatchers.IO) { runCatching { outbox(actorUrl, Network.Friendica, null).posts }.getOrDefault(emptyList()) }
        val shared = atomPosts("https://${host(actorUrl)}/feed/${nick(actorUrl)}/activity", actorUrl, Network.Friendica, handle(actor(actorUrl), actorUrl).removePrefix("@"))
        Page((own.await() + shared).distinctBy { it.nativeId }.sortedByDescending { it.createdAt }, null)
    }

    /** A Hubzilla forum: its ActivityPub outbox when the hub speaks it, else its public Atom feed. */
    suspend fun hubzillaForum(actorUrl: String, cursor: String?): Page =
        runCatching { outbox(actorUrl, Network.Hubzilla, cursor) }.getOrNull()?.takeIf { it.posts.isNotEmpty() || cursor != null }
            ?: Page(atomPosts("https://${host(actorUrl)}/feed/${nick(actorUrl)}", actorUrl, Network.Hubzilla, "${nick(actorUrl)}@${host(actorUrl)}").filter { !it.isReply }, null)
                .also { if (it.posts.isEmpty()) error("Members only.") }

    private fun nick(actorUrl: String) = actorUrl.trimEnd('/').substringAfterLast('/')

    private suspend fun atomPosts(feedUrl: String, actorUrl: String, n: Network, group: String): List<Post> = coroutineScope {
        val xml = interruptible(Dispatchers.IO) { execute(Request.Builder().url(feedUrl).header("User-Agent", AppConfig.USER_AGENT).build()).use { it.body.string() } }
        atomEntries(xml).map { e ->
            async(Dispatchers.IO) {
                // Atom has no pictures or handles; the author's ActivityPub profile does (asked once per author).
                val a = e.author?.let { u -> withTimeoutOrNull(AppConfig.AUTHOR_TIMEOUT_MS) { interruptible { runCatching { actor(u) }.getOrNull() } } }
                val handle = e.author?.let { handle(a, it) } ?: "@$group"
                Post(
                    id = "${n.name}:${e.id}", network = n,
                    author = a["name"].str?.ifBlank { null } ?: e.name ?: handle, handle = handle, avatar = href(a["icon"]),
                    createdAt = time(e.published), text = html(e.content), body = e.content, format = TextFormat.Html,
                    url = e.id, isReply = e.inReplyTo != null, nativeId = e.id, host = host(e.id), authorId = e.author.orEmpty(),
                    community = group, groupUrl = actorUrl,
                )
            }
        }.awaitAll()
    }

    data class AtomEntry(val id: String, val author: String?, val name: String?, val content: String, val published: String?, val inReplyTo: String?)

    private val entry = Regex("""<entry[\s>].*?</entry>""", RegexOption.DOT_MATCHES_ALL)

    private fun tag(e: String, name: String) = Regex("""<$name[^>]*>(.*?)</$name>""", RegexOption.DOT_MATCHES_ALL).find(e)?.groupValues?.get(1)?.trim()

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'").replace("&amp;", "&")

    /** The entries of an Atom feed (Friendica's), with what a post needs. */
    fun atomEntries(xml: String): List<AtomEntry> = entry.findAll(xml).mapNotNull { m ->
        // Hubzilla puts the author (and the forum's owner) first, each with an <id> of its own.
        val author = tag(m.value, "author")
        val e = m.value.replace(Regex("""<(author|zot:owner)>.*?</\1>""", RegexOption.DOT_MATCHES_ALL), "")
        AtomEntry(
            id = tag(e, "id")?.removePrefix("X-ZOT:") ?: return@mapNotNull null,
            author = author?.let { tag(it, "uri") },
            name = author?.let { tag(it, "poco:displayName") ?: tag(it, "name") }?.let(::unescape),
            content = unescape(tag(e, "content").orEmpty()),
            published = tag(e, "published"),
            inReplyTo = Regex("""<thr:in-reply-to[^>]*?\sref="([^"]+)"""").find(e)?.groupValues?.get(1),
        )
    }.toList()

    /** The first page of replies to the post [id], where its server lists them. */
    fun replies(id: String, n: Network): List<Post> {
        var c = fetch(id)["replies"] ?: return emptyList()
        if (c is JsonPrimitive) c = fetch(c.str ?: return emptyList())
        c["first"]?.let { f -> c = if (f is JsonPrimitive) fetch(f.str ?: return emptyList()) else f }
        return (c["orderedItems"] ?: c["items"]).list.take(40).mapNotNull { runCatching { post(it, n) }.getOrNull() }
    }
}

package app.marumaru.networks.loops

import app.marumaru.net.RequestBody
import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.platform.nowMillis
import app.marumaru.features.Profile
import app.marumaru.features.ProfileRef
import app.marumaru.features.Topic
import app.marumaru.model.Account
import app.marumaru.model.Comments
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.net.Page
import app.marumaru.net.bool
import app.marumaru.net.delete
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postMultipart
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.text.compact
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Loops (joinloops.org): short vertical video, federated over ActivityPub. Its own REST API under /api/v1, with
 * Laravel Passport OAuth for sign-in. Every list pages with an opaque `cursor` (meta.next_cursor). Blocking; run on IO.
 */
object Loops {
    private fun join(url: String, param: String?) = if (param == null) url else url + (if ('?' in url) "&" else "?") + param

    const val SCOPES = "user:read user:write video:read video:create"

    private fun base(host: String) = "https://$host/api"

    // ---------- reading ----------

    /** One page of [path] (under /api), mapped as videos. */
    fun page(host: String, path: String, token: String?, via: String?, cursor: String?, reader: kotlinx.coroutines.Job? = null): Page {
        val r = get(join("${base(host)}$path", cursor?.let { "cursor=${enc(it)}" }), token, reader = reader)
        val list = r["data"].list
        return Page(list.map { post(it, host, via) }, r["meta"]["next_cursor"].str?.takeIf { list.isNotEmpty() })
    }

    /** What anyone can watch: signed in, the server's For you; signed out, its short public showcase. */
    fun public(host: String, a: Account?, cursor: String?): Page =
        if (a?.network == Network.Loops && a.host == host) page(host, "/v0/feed/recommended?limit=20", a.token, a.key, cursor?.ifEmpty { null })
        else if (cursor == null) page(host, "/web/feed", null, null, null).copy(next = null)
        else Page(emptyList(), null)

    fun following(a: Account, cursor: String?, reader: kotlinx.coroutines.Job? = null) = page(a.host, "/v1/feed/following", a.token, a.key, cursor, reader)
    fun local(a: Account, cursor: String?) = page(a.host, "/v1/feed/local", a.token, a.key, cursor)
    /**
     * #[tag] on [host]. Loops only has feeds for the tags trending there, found by their exact spelling ("Cat", not
     * "cat"), so the server's own spelling is looked up first; a tag it doesn't trend is simply empty.
     */
    fun tag(host: String, tag: String, a: Account?, cursor: String?): Page {
        val name = trending(host).firstOrNull { it.equals(tag, ignoreCase = true) } ?: return Page(emptyList(), null)
        return page(host, "/v1/explore/tag-feed/${enc(name)}?limit=20", a?.token.takeIf { a?.host == host }, a?.key.takeIf { a?.host == host }, cursor)
    }

    /** Each server's trending tag names, kept ten minutes. */
    private val trendingCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private fun trending(host: String): List<String> = trendingCache[host]?.takeIf { nowMillis() - it.first < 600_000 }?.second
        ?: get("${base(host)}/v1/explore/tags")["data"].list.mapNotNull { it["name"].str }.also { trendingCache[host] = nowMillis() to it }

    /** The server's trending tags, busiest first. */
    fun trendingTags(host: String): List<Topic> = get("${base(host)}/v1/explore/tags")["data"].list.mapNotNull { t ->
        val name = t["name"].str ?: return@mapNotNull null
        Topic("#$name", t["count"].int?.let { "${compact(it)} videos" }, Network.Loops)
    }

    /** [ref] by account id (from a video) or by name (from a link); signed out, only the name lookup is open. */
    fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile {
        val signedIn = a?.network == Network.Loops && a.host == ref.host
        val t = a?.token.takeIf { signedIn }
        val via = ref.via ?: a?.key.takeIf { signedIn }
        val byId = ref.id.isNotEmpty() && ref.id.all(Char::isDigit)
        // Local people go by their bare name; people from other servers by name@server.
        val name = (ref.handle ?: ref.id).removePrefix("@").let { if (it.substringAfter('@', "") == ref.host) it.substringBefore('@') else it }
        val info = if (t != null && byId) get("${base(ref.host)}/v1/account/info/${ref.id}", t)["data"]
            else get("${base(ref.host)}/v1/account/username/${enc(name)}", t)["data"]
        val id = info["id"].str ?: error("${ref.host} couldn't find this account.")
        val following = t?.let { runCatching { get("${base(ref.host)}/v1/account/state/$id", it)["data"]["following"].bool }.getOrNull() }
        val posts = if (withPosts) profilePosts(ref.copy(id = id), a, null) else Page(emptyList(), null)
        return Profile(person(info, ref.host, via).copy(isFollowing = following), posts.posts, posts.next)
    }

    fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val signedIn = a?.network == Network.Loops && a.host == ref.host
        // Signed out there's only the first page; signed in it pages with a cursor.
        return if (signedIn) page(ref.host, "/v1/feed/account/${ref.id}/cursor?limit=20", a!!.token, a.key, cursor)
        else if (cursor == null) page(ref.host, "/v1/feed/account/${ref.id}", null, ref.via, null).copy(next = null)
        else Page(emptyList(), null)
    }

    /** Comments on a video (depth 1) with their replies under them (depth 2); a reply's own replies page from its comment. */
    fun comments(p: Post, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val videoId = p.threadId ?: p.nativeId
        if (p.id.startsWith("loops-c:")) {
            val r = get(join("${base(p.host)}/v1/video/comments/$videoId/replies?cr=${p.nativeId}", cursor?.let { "cursor=${enc(it)}" }))
            return r["data"].list.map { comment(it, p.host, p.via, videoId) to 1 } to r["meta"]["next_cursor"].str
        }
        val r = get(join("${base(p.host)}/v1/video/comments/$videoId", cursor?.let { "cursor=${enc(it)}" }))
        val list = r["data"].list.filterNot { it["tombstone"].bool }.flatMap { c ->
            listOf(comment(c, p.host, p.via, videoId) to 1) + c["children"].list.map { comment(it, p.host, p.via, videoId, parent = c["id"].str) to 2 }
        }
        return list to r["meta"]["next_cursor"].str?.takeIf { r["data"].list.isNotEmpty() }
    }

    fun searchVideos(host: String, a: Account?, q: String, cursor: String?): Page {
        val t = a?.token.takeIf { a?.host == host } ?: return Page(emptyList(), null) // search is for signed-in people only
        return page(host, "/v1/search?${query("query" to q, "type" to "videos", "limit" to "20")}", t, a!!.key, cursor)
    }

    fun searchPeople(host: String, a: Account?, q: String): List<Person> {
        val t = a?.token.takeIf { a?.host == host } ?: return emptyList()
        return get("${base(host)}/v1/search?${query("query" to q, "type" to "users", "limit" to "20")}", t)["data"].list.map { person(it, host, a!!.key) }
    }

    // ---------- acting (as a Loops account) ----------

    /** [p]'s id on [a]'s server: the same id when it came from there, else looked up by its link. */
    fun localId(a: Account, p: Post): String {
        if (p.host == a.host) return p.nativeId
        val url = p.url ?: error("This video has no link to look up on ${a.host}.")
        return remote(a, url)["videos"][0]["id"].str ?: error("${a.host} couldn't find this video.")
    }

    /** Looks up a link or @name@server on [a]'s server, fetching it over ActivityPub when it isn't known there yet. */
    private fun remote(a: Account, q: String) = post("${base(a.host)}/v1/search/remote", buildJsonObject { put("q", q) }, a.token)["data"]

    fun like(a: Account, p: Post, on: Boolean) {
        val h = base(a.host)
        if (p.id.startsWith("loops-c:")) {
            val vid = p.threadId ?: error("This comment has no video.")
            val parent = p.replyRoot?.first
            post("$h/v1/comments/${if (on) "like" else "unlike"}/$vid/${listOfNotNull(parent, p.nativeId).joinToString("/")}", buildJsonObject {}, a.token)
        } else post("$h/v1/video/${if (on) "like" else "unlike"}/${localId(a, p)}", buildJsonObject {}, a.token)
    }

    fun follow(a: Account, person: Person, on: Boolean) {
        val id = if (person.host == a.host) person.id
            else remote(a, person.handle)["users"][0]["id"].str ?: error("${a.host} couldn't find ${person.handle}.")
        post("${base(a.host)}/v1/account/${if (on) "follow" else "unfollow"}/$id", buildJsonObject {}, a.token)
    }

    fun block(a: Account, personId: String, on: Boolean) =
        post("${base(a.host)}/v1/account/${if (on) "block" else "unblock"}/$personId", buildJsonObject {}, a.token)

    /** Answers [parent]: a video gets a comment, a comment a reply (Loops nests one level, so deeper replies go to the top comment). */
    fun comment(a: Account, parent: Post, text: String) {
        val comment = parent.id.startsWith("loops-c:")
        val vid = if (comment) parent.threadId ?: error("This comment has no video.") else localId(a, parent)
        post("${base(a.host)}/v1/video/comments/$vid", buildJsonObject {
            put("comment", text)
            if (comment) put("parent_id", (parent.replyRoot?.first ?: parent.nativeId).toLong())
        }, a.token)
    }

    fun upload(a: Account, video: RequestBody, name: String, caption: String, sensitive: Boolean, lang: String?) {
        postMultipart(
            "${base(a.host)}/v1/studio/upload",
            listOfNotNull("description" to caption.take(200), "is_sensitive" to if (sensitive) "1" else "0", lang?.let { "lang" to it }),
            video, name, a.token, fileField = "video",
        )
    }

    fun delete(a: Account, p: Post) {
        val h = base(a.host)
        if (p.id.startsWith("loops-c:")) post("$h/v1/comments/delete/${p.threadId}/${listOfNotNull(p.replyRoot?.first, p.nativeId).joinToString("/")}", buildJsonObject {}, a.token)
        else post("$h/v1/video/delete/${p.nativeId}", buildJsonObject {}, a.token)
    }

    /** Everyone [a] blocks (ten a page; at most [pages] pages). */
    fun blocked(a: Account, pages: Int = 25): List<Person> {
        val out = mutableListOf<Person>()
        var cursor: String? = null
        repeat(pages) {
            val r = get(join("${base(a.host)}/v1/account/settings/blocked-accounts", cursor?.let { "cursor=${enc(it)}" }), a.token)
            out += r["data"].list.map { person(it["account"] ?: it, a.host, a.key) }
            cursor = r["meta"]["next_cursor"].str ?: return out
        }
        return out
    }

    /** A playable stream for [p] when its listing had none. */
    fun stream(p: Post): String = get("${base(p.host)}/v1/video/${p.nativeId}")["data"]["media"].let { it["src_url"].str ?: it["hls_url"].str }
        ?: error("This video has no playable stream.")

    fun me(host: String, token: String): JsonElement? = get("${base(host)}/v1/account/info/self", token)["data"]

    // ---------- mapping ----------

    /** "@name@server": local accounts are on [host]; remote ones carry their own server. */
    private fun handle(acct: JsonElement?, host: String): String {
        val u = acct["username"].str.orEmpty().removePrefix("@")
        return "@" + if ('@' in u) u else "$u@$host"
    }

    fun post(v: JsonElement?, host: String, via: String?): Post {
        val acct = v["account"]
        val m = v["media"]
        val w = m["width"].int
        val hgt = m["height"].int
        val caption = v["caption"].str.orEmpty()
        return Post(
            id = "loops:${v["url"].str ?: "$host/${v["id"].str}"}",
            network = Network.Loops,
            author = acct["display_name"].str?.ifBlank { null } ?: acct["name"].str ?: acct["username"].str.orEmpty(),
            handle = handle(acct, host),
            avatar = acct["avatar"].str,
            createdAt = time(v["created_at"].str),
            text = caption,
            body = caption,
            // Tag feeds leave the stream out for signed-out viewers: then the video's page stands in, and playing it asks for the stream.
            media = listOfNotNull((m["src_url"].str ?: m["hls_url"].str ?: v["url"].str?.takeIf { m["thumbnail"].str != null })?.let { src ->
                Media(
                    url = src, thumb = m["thumbnail"].str,
                    aspect = if (w != null && hgt != null && hgt > 0) w.toFloat() / hgt else 9f / 16f,
                    sensitive = v["is_sensitive"].bool, video = true, durationSec = m["duration"].int, alt = m["alt_text"].str,
                )
            }),
            url = v["url"].str,
            replies = v["comments"].int,
            forwards = v["shares"].int,
            appreciations = v["likes"].int,
            liked = v["has_liked"].bool,
            nsfw = v["is_sensitive"].bool,
            lang = v["lang"].str,
            nativeId = v["id"].str.orEmpty(),
            host = host,
            via = via,
            authorId = acct["id"].str.orEmpty(),
        )
    }

    /** A comment, or with [parent] a reply to that comment ([Post.replyRoot] keeps the comment's id for liking and answering). */
    private fun comment(c: JsonElement?, host: String, via: String?, videoId: String, parent: String? = null): Post {
        val acct = c["account"]
        val text = c["caption"].str.orEmpty()
        return Post(
            id = "loops-c:${c["url"].str ?: c["id"].str}",
            network = Network.Loops,
            author = acct["display_name"].str?.ifBlank { null } ?: acct["name"].str ?: acct["username"].str.orEmpty(),
            handle = handle(acct, host),
            avatar = acct["avatar"].str,
            createdAt = time(c["created_at"].str),
            text = text,
            body = text,
            url = c["url"].str,
            replies = c["replies"].int,
            appreciations = c["likes"].int,
            liked = c["liked"].bool,
            threadId = videoId,
            replyRoot = (parent ?: c["comment_id"].str)?.let { it to "" },
            isReply = true,
            nativeId = c["id"].str.orEmpty(),
            host = host,
            via = via,
            authorId = acct["id"].str.orEmpty(),
        )
    }

    fun person(p: JsonElement?, host: String, via: String?) = Person(
        network = Network.Loops,
        id = p["id"].str.orEmpty(),
        name = p["display_name"].str?.ifBlank { null } ?: p["name"].str ?: p["username"].str.orEmpty(),
        handle = handle(p, host),
        avatar = p["avatar"].str,
        host = host,
        bio = p["bio"].str.orEmpty(),
        followers = p["follower_count"].int,
        following = p["following_count"].int,
        posts = p["post_count"].int,
        via = via,
    )
}

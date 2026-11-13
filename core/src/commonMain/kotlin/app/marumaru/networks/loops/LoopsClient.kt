package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Loops (joinloops.org): short vertical video, federated over ActivityPub. Its own REST API under /api/v1, with
 * Laravel Passport OAuth for sign-in. Every list pages with an opaque `cursor` (meta.next_cursor).
 */
object LoopsClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val moderation get() = LoopsModeration
    override val account get() = LoopsAccount
    override val signIn get() = LoopsSignIn
    override val directory get() = LoopsDirectory
    override val messages get() = LoopsMessages
    override val federation get() = Federation.ActivityPub
    override val renews get() = true

    private val caps = Capabilities(charLimit = 200, reposts = false, needsVideo = true, banner = false)
    override fun capabilities(a: Account?) = caps

    const val SCOPES = "user:read user:write video:read video:create"

    internal fun base(host: String) = "https://$host/api"

    private fun Account?.on(host: String) = this?.takeIf { it.network == Network.Loops && it.host == host }

    internal suspend fun call(url: String, token: String? = null, post: Boolean = false, body: kotlinx.serialization.json.JsonObject = buildJsonObject {}) =
        Req(url).let { if (post) it.post(jsonBody(body)) else it }.fetch(token)

    // ---------- reading ----------

    /** One page of [path] (under /api), mapped as videos. */
    suspend fun page(host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val r = call(Paged.join("${base(host)}$path", cursor?.let { "cursor=${enc(it)}" }), token)
        val list = r["data"].list
        return Page(list.map { post(it, host, via) }, r["meta"]["next_cursor"].str?.takeIf { list.isNotEmpty() })
    }

    /** What anyone can watch: signed in, the server's For you; signed out, its short public showcase. */
    override suspend fun popular(host: String, a: Account?, cursor: String?): Page =
        if (a?.network == Network.Loops && a.host == host) page(host, "/v0/feed/recommended?limit=20", a.token, a.key, cursor?.ifEmpty { null })
        else if (cursor == null) page(host, "/web/feed", null, null, null).copy(next = null)
        else Page(emptyList(), null)

    override suspend fun home(a: Account, cursor: String?) = Session.withToken(a) { t -> page(a.host, "/v1/feed/following", t, a.key, cursor) }

    override suspend fun local(host: String, a: Account?, cursor: String?): Page {
        val me = a.on(host) ?: return Page(emptyList(), null)
        return Session.withToken(me) { t -> page(host, "/v1/feed/local", t, me.key, cursor) }
    }
    /**
     * #[tag] on [host]. Loops only has feeds for the tags trending there, found by their exact spelling ("Cat", not
     * "cat"), so the server's own spelling is looked up first; a tag it doesn't trend is simply empty.
     */
    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?): Page {
        val h = host.ifEmpty { a?.host ?: Browse.host(Network.Loops) }
        val name = unlessMissing { trending(h) }?.firstOrNull { it.equals(tag, ignoreCase = true) } ?: return Page(emptyList(), null)
        return tagFeed(h, name, a, cursor)
    }

    private suspend fun tagFeed(host: String, name: String, a: Account?, cursor: String?): Page {
        return page(host, "/v1/explore/tag-feed/${enc(name)}?limit=20", a?.token.takeIf { a?.host == host }, a?.key.takeIf { a?.host == host }, cursor)
    }

    /** Each server's trending tag names, kept ten minutes. */
    private val trendingCache = SafeMap<String, Pair<Long, List<String>>>()
    private suspend fun trending(host: String): List<String> = trendingCache[host]?.takeIf { nowMillis() - it.first < 600_000 }?.second
        ?: call("${base(host)}/v1/explore/tags")["data"].list.mapNotNull { it["name"].str }.also { trendingCache[host] = nowMillis() to it }

    /** The server's trending tags, busiest first. */
    suspend fun trendingTags(host: String): List<Topic> = call("${base(host)}/v1/explore/tags")["data"].list.mapNotNull { t ->
        val name = t["name"].str ?: return@mapNotNull null
        Topic("#$name", t["count"].int?.let { "${compact(it)} videos" }, Network.Loops)
    }

    /** [ref] by account id (from a video) or by name (from a link); signed out, only the name lookup is open. */
    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile {
        val signedIn = a?.network == Network.Loops && a.host == ref.host
        val t = a?.token.takeIf { signedIn }
        val via = ref.via ?: a?.key.takeIf { signedIn }
        val byId = ref.id.isNotEmpty() && ref.id.all(Char::isDigit)
        // Local people go by their bare name; people from other servers by name@server.
        val name = (ref.handle ?: ref.id).removePrefix("@").let { if (it.substringAfter('@', "") == ref.host) it.substringBefore('@') else it }
        val info = if (t != null && byId) call("${base(ref.host)}/v1/account/info/${ref.id}", t)["data"]
            else call("${base(ref.host)}/v1/account/username/${enc(name)}", t)["data"]
        val id = info["id"].str ?: error("${ref.host} couldn't find this account.")
        val following = t?.let { runCatching { call("${base(ref.host)}/v1/account/state/$id", it)["data"]["following"].bool }.getOrNull() }
        val posts = if (withPosts) profilePosts(ref.copy(id = id), a, null) else Page(emptyList(), null)
        return Profile(person(info, ref.host, via).copy(isFollowing = following), posts.posts, posts.next)
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val signedIn = a?.network == Network.Loops && a.host == ref.host
        // Signed out there's only the first page; signed in it pages with a cursor.
        return if (signedIn) page(ref.host, "/v1/feed/account/${ref.id}/cursor?limit=20", a!!.token, a.key, cursor)
        else if (cursor == null) page(ref.host, "/v1/feed/account/${ref.id}", null, ref.via, null).copy(next = null)
        else Page(emptyList(), null)
    }

    /** Comments on a video (depth 1) with their replies under them (depth 2); a reply's own replies page from its comment. */
    override suspend fun thread(p: Post, a: Account?) = moreReplies(p, a, null).let { (down, next) -> Thread(emptyList(), p, down, next) }

    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val videoId = p.threadId ?: p.nativeId
        if (p.id.startsWith("loops-c:")) {
            val r = call(Paged.join("${base(p.host)}/v1/video/comments/$videoId/replies?cr=${p.nativeId}", cursor?.let { "cursor=${enc(it)}" }))
            return r["data"].list.map { comment(it, p.host, p.via, videoId) to 1 } to r["meta"]["next_cursor"].str
        }
        val r = call(Paged.join("${base(p.host)}/v1/video/comments/$videoId", cursor?.let { "cursor=${enc(it)}" }))
        val list = r["data"].list.filterNot { it["tombstone"].bool }.flatMap { c ->
            listOf(comment(c, p.host, p.via, videoId) to 1) + c["children"].list.map { comment(it, p.host, p.via, videoId, parent = c["id"].str) to 2 }
        }
        return list to r["meta"]["next_cursor"].str?.takeIf { r["data"].list.isNotEmpty() }
    }

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        val t = a?.token.takeIf { a?.host == host } ?: return Page(emptyList(), null) // search is for signed-in people only
        return page(host, "/v1/search?${query("query" to q, "type" to "videos", "limit" to "20")}", t, a!!.key, cursor)
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String): List<Person> {
        val t = a?.token.takeIf { a?.host == host } ?: return emptyList()
        return call("${base(host)}/v1/search?${query("query" to q, "type" to "users", "limit" to "20")}", t)["data"].list.map { person(it, host, a!!.key) }
    }

    // ---------- acting (as a Loops account) ----------

    /** [p]'s id on [a]'s server: the same id when it came from there, else looked up by its link. */
    override suspend fun resolvePost(a: Account, p: Post): String {
        val url = p.url ?: error("This video has no link to look up on ${a.host}.")
        return remote(a, url)["videos"][0]["id"].str ?: error("${a.host} couldn't find this video.")
    }

    /** Looks up a link or @name@server on [a]'s server, fetching it over ActivityPub when it isn't known there yet. */
    private suspend fun remote(a: Account, q: String) = call("${base(a.host)}/v1/search/remote", a.token, post = true, body = buildJsonObject { put("q", q) })["data"]

    override suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef {
        val h = handle.removePrefix("@").let { if ('@' in it) it else "$it@$host" }
        return ProfileRef(Network.Loops, host, h, via, handle = "@$h")
    }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        val h = base(a.host)
        if (p.id.startsWith("loops-c:")) {
            val vid = p.threadId ?: error("This comment has no video.")
            val parent = p.replyRoot?.first
            call("$h/v1/comments/${if (on) "like" else "unlike"}/$vid/${listOfNotNull(parent, p.nativeId).joinToString("/")}", t, post = true)
        } else call("$h/v1/video/${if (on) "like" else "unlike"}/${idOn(a, p)}", t, post = true)
        p.copy(liked = on)
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = error("${p.sourceName} doesn't have reposts.")

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = Session.withToken(a) { t ->
        val id = if (person.host == a.host) person.id
            else remote(a.copy(token = t), person.handle)["users"][0]["id"].str ?: error("${a.host} couldn't find ${person.handle}.")
        call("${base(a.host)}/v1/account/${if (on) "follow" else "unfollow"}/$id", t, post = true)
        person.copy(isFollowing = on)
    }

    internal suspend fun block(a: Account, personId: String, on: Boolean) =
        Session.withToken(a) { t -> call("${base(a.host)}/v1/account/${if (on) "block" else "unblock"}/$personId", t, post = true) }

    /** Answers [parent]: a video gets a comment, a comment a reply (Loops nests one level, so deeper replies go to the top comment); otherwise uploads. */
    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? = Session.withToken(a) { t ->
        val parent = d.replyTo
        if (parent != null) {
            val comment = parent.id.startsWith("loops-c:")
            val vid = if (comment) parent.threadId ?: error("This comment has no video.") else idOn(a, parent)
            call("${base(a.host)}/v1/video/comments/$vid", t, post = true, body = buildJsonObject {
                put("comment", d.text)
                if (comment) put("parent_id", (parent.replyRoot?.first ?: parent.nativeId).toLong())
            })
        } else {
            val v = d.video!!
            Req("${base(a.host)}/v1/studio/upload").post(Body.Multipart(
                listOfNotNull("description" to d.text.take(200), "is_sensitive" to if (d.cw?.isNotBlank() == true) "1" else "0", d.lang?.let { "lang" to it }),
                listOf(FilePart("video", v.name, v.body)),
            )).fetch(t)
        }
        null
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) = error("Loops posts can't be edited from here")

    override suspend fun delete(a: Account, p: Post) {
        Session.withToken(a) { t ->
            val h = base(a.host)
            if (p.id.startsWith("loops-c:")) call("$h/v1/comments/delete/${p.threadId}/${listOfNotNull(p.replyRoot?.first, p.nativeId).joinToString("/")}", t, post = true)
            else call("$h/v1/video/delete/${p.nativeId}", t, post = true)
        }
    }

    /** Everyone [a] blocks (ten a page; at most [pages] pages). */
    internal suspend fun blocked(a: Account, pages: Int = AccountSync.PAGES): List<Person> = Session.withToken(a) { t ->
        val out = mutableListOf<Person>()
        var cursor: String? = null
        for (i in 0 until pages) {
            val r = call(Paged.join("${base(a.host)}/v1/account/settings/blocked-accounts", cursor?.let { "cursor=${enc(it)}" }), t)
            out += r["data"].list.map { person(it["account"] ?: it, a.host, a.key) }
            cursor = r["meta"]["next_cursor"].str ?: break
        }
        out
    }

    /** Tag feeds leave the stream out for signed-out viewers: the video's page stands in, and playing it asks for the stream. */
    override suspend fun playable(p: Post, m: Media): String =
        if (m.url != p.url) m.url else call("${base(p.host)}/v1/video/${p.nativeId}")["data"]["media"].let { it["src_url"].str ?: it["hls_url"].str }
            ?: error("This video has no playable stream.")

    internal suspend fun me(host: String, token: String): JsonElement? = call("${base(host)}/v1/account/info/self", token)["data"]

    override suspend fun feeds(a: Account): List<FeedSource> {
        fun src(kind: String, param: String, title: String, subtitle: String) = FeedSource(a.key, Network.Loops, kind, param, title, subtitle)
        return buildList {
            add(src("foryou", "", "For you", "Picked for you on ${a.host}"))
            add(src("local", "", "Local", "Newest on ${a.host}"))
            runCatching { trendingTags(a.host) }.getOrDefault(emptyList()).forEach { add(src("tag", it.name.removePrefix("#"), it.name, it.detail.orEmpty())) }
        }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?) = when (f.kind) {
        "foryou" -> popular(a.host, a, cursor)
        "local" -> local(a.host, a, cursor)
        else -> tag(a.host, a, f.param, cursor)
    }

    /** Sign-ins store the account id after the client id and secret. */
    override suspend fun ownId(a: Account) = a.extra?.split('\n')?.getOrNull(2) ?: me(a.host, a.token)["id"].str.orEmpty()

    /** Newest page only: Loops pages notifications by cursor, not by the oldest one shown. */
    override suspend fun notifications(a: Account, older: Notice?): List<Notice> = if (older != null) emptyList() else Session.withToken(a) { t ->
        call("${base(a.host)}/v1/account/notifications", t)["data"].list.mapNotNull { n ->
            val type = n["type"].str ?: return@mapNotNull null
            val kind = when {
                type == "new_follower" -> NoticeKind.Follow
                type.endsWith("like") -> NoticeKind.Reaction
                type.endsWith("share") -> NoticeKind.Repost
                "comment" in type || "reply" in type -> NoticeKind.Reply
                else -> NoticeKind.Other
            }
            Notice("${a.key}:${n["id"].str}", Network.Loops, kind, n["actor"]?.let { person(it, a.host, a.key) }, "", time(n["created_at"].str))
        }
    }

    override suspend fun renew(a: Account): Account {
        val (id, secret) = a.extra?.split('\n')?.takeIf { it.size >= 2 } ?: error("Sign in to Loops again.")
        val t = Req("https://${a.host}/oauth/token").post(Body.Form(listOf(
            "client_id" to id, "client_secret" to secret, "grant_type" to "refresh_token", "refresh_token" to a.refresh.orEmpty(), "scope" to SCOPES,
        ))).fetch()
        return a.copy(token = t["access_token"].str ?: error("Sign in to Loops again."), refresh = t["refresh_token"].str ?: a.refresh)
    }

    // ---------- Discover ----------

    /** Every Loops server's trending tags and popular videos, merged; more come from your own For you. */
    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val mine = b.account?.takeIf { it.network == Network.Loops }
        val tags = b.tags()
        val posts = b.posts()
        b.waves { s ->
            runCatching { posts += popular(s, mine?.takeIf { it.host == s }, null).posts }
            runCatching { Discover.countTags(tags, call("https://$s/api/v1/explore/tags")["data"].list, "name") { it["count"].int ?: 0 } }
        }
        return { DiscoverPage(Discover.topTags(tags, Network.Loops, "videos"), posts = Discover.mergeTrending(posts.toList()).take(Discover.MAX_POSTS), next = mine?.let { "" }) }
    }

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

/** Direct messages and groups (/api/v1/dm), readable by the server. Message requests appear once accepted on Loops. */
object LoopsMessages : MessagesPart {
    private fun dm(a: Account) = "${LoopsClient.base(a.host)}/v1/dm"

    // Participant ids are on the account's own server, so people keep that host for following and blocking.
    private fun person(p: JsonElement?, a: Account) = LoopsClient.person(p, a.host, a.key).copy(
        handle = "@" + p["username"].str.orEmpty().removePrefix("@").let { u -> if ('@' in u) u else "$u@${p["domain"].str ?: a.host}" },
    )

    private fun text(m: JsonElement?) = m["body"].str ?: m["video"]["url"].str ?: m["video"]["share_url"].str.orEmpty()

    private fun conversation(c: JsonElement?, a: Account) = Conversation(
        a.key, Network.Loops, c["id"].str.orEmpty(), c["participants"].list.map { person(it, a) }, text(c["last_message"]),
        time(c["updated_at"].str ?: c["last_message"]["created_at"].str), c["unread"].bool,
        request = c["state"].str == "request", group = c["type"].str == "group",
    )

    private fun withCursor(url: String, cursor: String?) = Paged.join(url, cursor?.let { "cursor=${enc(it)}" })

    override suspend fun conversations(a: Account, cursor: String?) = Session.withToken(a) { t ->
        // Message requests are listed apart on Loops; they come first, on the first page.
        val requests = if (cursor == null) runCatching { LoopsClient.call("${dm(a)}/conversations?filter=requests&limit=40", t)["data"].list.map { conversation(it, a) } }.getOrDefault(emptyList()) else emptyList()
        val r = LoopsClient.call(withCursor("${dm(a)}/conversations?limit=40", cursor), t)
        Chunk(requests + r["data"].list.map { conversation(it, a) }, r["meta"]["next_cursor"].str)
    }

    override val requests get() = true
    override suspend fun answerRequest(a: Account, c: Conversation, accept: Boolean) {
        Session.withToken(a) { t -> LoopsClient.call("${dm(a)}/conversations/${c.ref}/${if (accept) "accept" else "decline"}", t, post = true) }
    }

    override val canLeave get() = true
    override suspend fun leave(a: Account, c: Conversation) {
        Session.withToken(a) { t -> LoopsClient.call("${dm(a)}/conversations/${c.ref}/${if (c.group) "leave" else "hide"}", t, post = true) }
    }

    override suspend fun messages(a: Account, c: Conversation, cursor: String?) = Session.withToken(a) { t ->
        val others = c.people.mapTo(HashSet()) { it.id }
        val r = LoopsClient.call(withCursor("${dm(a)}/conversations/${c.ref}/messages?limit=50", cursor), t)
        Chunk(r["data"].list.map { m -> Message(m["id"].str.orEmpty(), m["sender_id"].str !in others, text(m), time(m["created_at"].str)) }.sortedBy { it.at }, r["meta"]["next_cursor"].str)
    }

    override suspend fun markRead(a: Account, c: Conversation) {
        Session.withToken(a) { t -> LoopsClient.call("${dm(a)}/conversations/${c.ref}/read", t, post = true) }
    }

    override suspend fun send(a: Account, c: Conversation, text: String) {
        Session.withToken(a) { t ->
            LoopsClient.call("${dm(a)}/messages", t, post = true, body = buildJsonObject { put("conversation_id", c.ref.toLong()); put("type", "text"); put("body", text) })
        }
    }

    override suspend fun start(a: Account, person: Person) = Session.withToken(a) { t ->
        val id = if (person.host == a.host) person.id
            else LoopsClient.call("${LoopsClient.base(a.host)}/v1/search/remote", t, post = true, body = buildJsonObject { put("q", person.handle) })["data"]["users"][0]["id"].str
                ?: error("${a.host} couldn't find ${person.handle}.")
        conversation(LoopsClient.call("${dm(a)}/conversations/lookup", t, post = true, body = buildJsonObject { put("participant_id", id.toLong()) })["data"], a)
            .let { if (it.people.isEmpty()) it.copy(people = listOf(person)) else it }
    }
}

/** Reports and blocks (Loops has no mutes and blocks only people on your own server). */
object LoopsModeration : ModerationPart {
    override val canMute get() = false

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val p = x.post
        val id = p?.let { LoopsClient.idOn(a, it) } ?: x.authorId
        Session.withToken(a) { t ->
            LoopsClient.call("${LoopsClient.base(a.host)}/v1/report", t, post = true, body = buildJsonObject {
                put("type", when { p == null -> "profile"; p.id.startsWith("loops-c:") -> if (p.replyRoot != null) "reply" else "comment"; else -> "video" })
                put("id", id)
                put("key", when (reason) {
                    ReportReason.Spam -> 1019; ReportReason.Harassment -> 1012; ReportReason.Sexual -> 1016; ReportReason.Violence -> 1011
                    ReportReason.Illegal -> 1020; ReportReason.Misleading -> 1018; ReportReason.Other -> 1026
                })
                comment.trim().takeIf { it.isNotEmpty() }?.let { put("comment", it.take(500)) }
            })
        }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) {
        if (x.host != a.host) error("Block people from other servers on ${a.host}.")
        LoopsClient.block(a, x.authorId, on)
    }

    override suspend fun mute(a: Account, x: Target, on: Boolean) = error("Loops has no mutes. Block them instead.")

    override suspend fun blocks(a: Account) = LoopsClient.blocked(a).map { p -> BlockEntry(BlockKind.Blocked, p.name, p.handle) { LoopsClient.block(a, p.id, false) } }

    override suspend fun synced(a: Account) = AccountBlocks(people = LoopsClient.blocked(a).mapTo(HashSet()) { it.handle.removePrefix("@").lowercase() })
}

object LoopsAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) {
        Session.withToken(a) { t -> LoopsClient.call("${LoopsClient.base(a.host)}/v1/account/settings/profile-bio", t, post = true, body = buildJsonObject { put("name", name); put("bio", bio) }) }
    }

    /** Loops profiles have no banner. */
    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        avatar ?: return
        Session.withToken(a) { t ->
            Req("${LoopsClient.base(a.host)}/v1/account/settings/update-avatar").post(Body.Multipart(emptyList(), listOf(FilePart("avatar", "avatar.jpg", Upload("image/jpeg", avatar))))).fetch(t)
        }
    }
}

/** Laravel Passport OAuth. Apps register with a JSON list of redirect addresses. */
object LoopsSignIn : SignInPart {
    override val browser get() = true

    override suspend fun authorizeUrl(host: String, store: PendingStore): String {
        val app = Req("https://$host/api/v1/apps").post(jsonBody(buildJsonObject {
            put("client_name", "MaruMaru")
            put("redirect_uris", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(REDIRECT_URI)) })
        })).fetch()
        val state = newState()
        store.pending = PendingAuth(Network.Loops, host, state, app["client_id"].str ?: error("$host didn't register the app."), app["client_secret"].str)
        return "https://$host/oauth/authorize?" + query(
            "client_id" to app["client_id"].str!!, "redirect_uri" to REDIRECT_URI, "response_type" to "code", "scope" to LoopsClient.SCOPES, "state" to state,
        )
    }

    override suspend fun finish(params: io.ktor.http.Parameters, p: PendingAuth): Account {
        params["error"]?.let { error(params["error_description"] ?: "Sign-in was cancelled.") }
        require(params["state"] == p.state) { "That sign-in link doesn't match. Start again." }
        val code = params["code"] ?: error("${p.host} didn't send a sign-in code.")
        val t = Req("https://${p.host}/oauth/token").post(Body.Form(listOf(
            "grant_type" to "authorization_code", "code" to code, "client_id" to p.clientId.orEmpty(),
            "client_secret" to p.clientSecret.orEmpty(), "redirect_uri" to REDIRECT_URI,
        ))).fetch()
        val token = t["access_token"].str ?: error("${p.host} didn't issue a token.")
        val me = LoopsClient.me(p.host, token)
        // extra: client id and secret (to renew the token), then the account id.
        return Account(Network.Loops, p.host, "@${me["username"].str}@${p.host}", token, t["refresh_token"].str, "${p.clientId}\n${p.clientSecret.orEmpty()}\n${me["id"].str}")
    }
}

/** Loops servers from FediDB. */
object LoopsDirectory : DirectoryPart {
    override val software = setOf("loops")
    override fun defaultServer(lang: String) = "loops.video"
    override suspend fun servers() = Servers.forkServers("loops", 2, Network.Loops).sortedByDescending { it.users ?: 0 }
    override suspend fun details(host: String) = Servers.nodeinfoDetails(Network.Loops, host)
    override fun signUpPage(host: String) = "https://$host/register"
}

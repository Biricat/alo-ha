package app.marumaru

import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.readText

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Misskey and its forks (Sharkey, Iceshrimp, CherryPick, Firefish, ...), which keep its API: every call is a POST
 * with a JSON body, the token going in it as `i`.
 */
object MisskeyClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val moderation get() = MisskeyModeration
    override val lists get() = MisskeyLists
    override val messages get() = MisskeyMessages
    override val push get() = MisskeyPush
    override val stream get() = MisskeyStream
    override val groups get() = MisskeyGroups
    override val account get() = MisskeyAccount
    override val signIn get() = MisskeySignIn
    override val directory get() = MisskeyDirectory
    override val federation get() = Federation.ActivityPub
    override val reachRank get() = 2
    override val trendsPerServer get() = true

    private val caps = Capabilities(
        charLimit = 3000, nativeQuotes = true, polls = true, edits = true, bookmarks = true, threads = true,
        followRequests = true, connections = true, tags = true, search = true,
    )
    override fun capabilities(a: Account?) = caps

    /** One API call: POST https://[host]/api/[path] with [body], plus the token when there is one. */
    internal suspend fun api(host: String, path: String, token: String? = null, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): JsonElement =
        Req("https://$host/api/$path").post(jsonBody(buildJsonObject { token?.let { put("i", it) }; body() })).fetch()

    /** Notes: older pages via untilId = the last note id. */
    internal suspend fun page(host: String, path: String, token: String?, via: String?, cursor: String?, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): Page {
        val list = api(host, path, token) { put("limit", 30); body(); cursor?.let { put("untilId", it) } }.list
        return Page(list.map { misskeyPost(it, host, via) }, list.lastOrNull()?.get("id").str)
    }

    private fun Account?.on(host: String) = this?.takeIf { it.host == host }

    /** [handle]'s id on [a]'s server (people from other servers are looked up by user@host). */
    internal suspend fun userId(a: Account, handle: String, local: String? = null): String {
        if (local != null) return local
        val (user, host) = handle.removePrefix("@").split('@').let { it[0] to it.getOrNull(1) }
        return api(a.host, "users/show", a.token) { put("username", user); host?.takeIf { it != a.host }?.let { put("host", it) } }["id"].str
            ?: error("${a.host} couldn't find $handle.")
    }

    // ---------- people and posts ----------

    override suspend fun resolvePost(a: Account, p: Post): String {
        val url = p.url ?: error("This post has no link to look up on ${a.host}.")
        return api(a.host, "ap/show", a.token) { put("uri", url) }["object"]["id"].str ?: error("${a.host} couldn't find this post.")
    }

    override suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef {
        val h = handle.removePrefix("@")
        val (user, server) = h.split('@').let { it[0] to it.getOrNull(1) }
        val id = api(host, "users/show") { put("username", user); server?.takeIf { it != host }?.let { put("host", it) } }["id"].str ?: error("$host couldn't find @$h.")
        return ProfileRef(Network.Misskey, host, id, via)
    }

    override suspend fun resolvePerson(a: Account, handle: String): ProfileRef {
        val (user, server) = handle.removePrefix("@").split('@').let { it[0] to it.getOrNull(1) }
        val id = api(a.host, "users/show", a.token) { put("username", user); server?.let { put("host", it) } }["id"].str
            ?: error("${a.host} couldn't find $handle. It may block ${server.orEmpty()}.")
        return ProfileRef(Network.Misskey, a.host, id, a.key)
    }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post {
        val id = idOn(a, p)
        api(a.host, "notes/reactions/${if (on) "create" else "delete"}", a.token) { put("noteId", id); if (on) put("reaction", "❤") }
        return p.copy(liked = on)
    }

    /** React with [emoji] (or take your reaction back). One reaction per note: an earlier one is replaced. */
    suspend fun react(a: Account, p: Post, emoji: String, on: Boolean): Post {
        val id = idOn(a, p)
        if (on) {
            p.reactions.firstOrNull { it.mine }?.let { api(a.host, "notes/reactions/delete", a.token) { put("noteId", id) } }
            api(a.host, "notes/reactions/create", a.token) { put("noteId", id); put("reaction", emoji.replace("@.:", ":")) }
        } else {
            api(a.host, "notes/reactions/delete", a.token) { put("noteId", id) }
        }
        val others = p.reactions.map { r ->
            when {
                r.mine -> r.copy(count = r.count - 1, mine = false)
                r.emoji == emoji && on -> r.copy(count = r.count + 1, mine = true)
                else -> r
            }
        }.filter { it.count > 0 }
        val added = if (on && others.none { it.emoji == emoji }) listOf(Reaction(emoji, 1, p.reactions.firstOrNull { it.emoji == emoji }?.url, true)) else emptyList()
        return p.copy(reactions = (others + added).sortedByDescending { it.count }, liked = on)
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post {
        val id = idOn(a, p)
        if (on) api(a.host, "notes/create", a.token) { put("renoteId", id) } else api(a.host, "notes/unrenote", a.token) { put("noteId", id) }
        return p.copy(reposted = on)
    }

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person {
        val id = userId(a, person.handle, person.id.takeIf { person.host == a.host })
        api(a.host, "following/${if (on) "create" else "delete"}", a.token) { put("userId", id) }
        return person.copy(isFollowing = on)
    }

    // ---------- feeds ----------

    override suspend fun home(a: Account, cursor: String?) = page(a.host, "notes/timeline", a.token, a.key, cursor)

    /** Featured notes, then (when they stop early or repeat) the global timeline: the fediverse as this server sees it. */
    override suspend fun popular(host: String, a: Account?, cursor: String?): Page {
        val t = a?.token
        if (cursor?.startsWith(TIMELINE) == true) return continuing { page(host, "notes/global-timeline", t, a?.key, cursor.removePrefix(TIMELINE).ifEmpty { null }) }
        val p = page(host, "notes/featured", t, a?.key, cursor)
        return if (p.posts.isEmpty() || p.next == null || p.next == cursor) p.copy(next = TIMELINE) else p
    }

    override suspend fun local(host: String, a: Account?, cursor: String?) = page(host, "notes/local-timeline", null, null, cursor)

    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?) =
        page(host, "notes/search-by-tag", a?.token, a?.key, cursor) { put("tag", tag) }

    override suspend fun feeds(a: Account): List<FeedSource> {
        fun src(kind: String, param: String, title: String, subtitle: String) = FeedSource(a.key, Network.Misskey, kind, param, title, subtitle)
        return buildList {
            add(src("local", "", "Local", "Everyone on ${a.host}"))
            add(src("social", "", "Social", "Home plus local"))
            add(src("global", "", "Global", "Everyone ${a.host} knows about"))
            api(a.host, "antennas/list", a.token).list.forEach { add(src("antenna", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Antenna")) }
            api(a.host, "users/lists/list", a.token).list.forEach { add(src("list", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Your list")) }
            api(a.host, "channels/followed", a.token) { put("limit", 50) }.list.forEach { add(src("channel", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Channel")) }
        }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?): Page {
        val (endpoint, extra) = when (f.kind) {
            "local" -> "notes/local-timeline" to null
            "social" -> "notes/hybrid-timeline" to null
            "global" -> "notes/global-timeline" to null
            "antenna" -> "antennas/notes" to ("antennaId" to f.param)
            "list" -> "notes/user-list-timeline" to ("listId" to f.param)
            else -> "channels/timeline" to ("channelId" to f.param)
        }
        return page(a.host, endpoint, a.token, a.key, cursor) { extra?.let { (k, v) -> put(k, v) } }
    }

    /** Older sign-ins didn't store the account id, so it's looked up. */
    override suspend fun ownId(a: Account) = a.extra ?: api(a.host, "i", a.token)["id"].str.orEmpty()

    // ---------- your posts ----------

    override suspend fun delete(a: Account, p: Post) {
        val id = idOn(a, p)
        api(a.host, "notes/delete", a.token) { put("noteId", id) }
    }

    override suspend fun bookmark(a: Account, p: Post, on: Boolean): Post {
        val id = idOn(a, p)
        api(a.host, "notes/favorites/${if (on) "create" else "delete"}", a.token) { put("noteId", id) }
        return p.copy(bookmarked = on)
    }

    override suspend fun bookmarks(a: Account) = api(a.host, "i/favorites", a.token) { put("limit", 50) }.list.mapNotNull { f -> f["note"]?.let { misskeyPost(it, a.host, a.key) } }

    override suspend fun votePoll(a: Account, p: Post, choices: Set<Int>): Post {
        val poll = p.poll ?: error("No poll here.")
        val id = idOn(a, p)
        choices.forEach { c -> api(a.host, "notes/polls/vote", a.token) { put("noteId", id); put("choice", c) } }
        return p.copy(poll = poll.copy(voted = choices, options = poll.options.mapIndexed { i, o -> if (i in choices) o.copy(votes = (o.votes ?: 0) + 1) else o }))
    }

    // ---------- threads and people ----------

    private val postLink = Regex("""^https://([^/]+)/notes/([a-z0-9]+)/?$""")

    override fun isPostLink(url: String) = postLink.containsMatchIn(url)

    override suspend fun postFromLink(url: String): Post? {
        val m = postLink.find(url) ?: return null
        return misskeyPost(api(m.groupValues[1], "notes/show") { put("noteId", m.groupValues[2]) }, m.groupValues[1], null)
    }

    override suspend fun thread(p: Post, a: Account?): Thread {
        val up = api(p.host, "notes/conversation", a.on(p.host)?.token) { put("noteId", p.nativeId); put("limit", 30) }.list.map { misskeyPost(it, p.host, p.via) }.reversed()
        val (down, next) = moreReplies(p, a, null)
        return Thread(up, p, down, next)
    }

    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val list = api(p.host, "notes/children", a.on(p.host)?.token) { put("noteId", p.nativeId); put("limit", 30); cursor?.let { put("untilId", it) } }.list
        return list.map { misskeyPost(it, p.host, p.via) to 1 } to list.lastOrNull()?.get("id").str
    }

    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile = coroutineScope {
        val mine = a.on(ref.host)
        val via = ref.via ?: mine?.key
        val person = async(Dispatchers.IO) { misskeyPerson(api(ref.host, "users/show", mine?.token) { put("userId", ref.id); put("limit", 30) }, ref.host, via) }
        val posts = async(Dispatchers.IO) { if (!withPosts) Page(emptyList(), null) else profilePosts(ref, a, null) }
        Profile(person.await(), posts.await().posts, posts.await().next)
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val mine = a.on(ref.host)
        return page(ref.host, "users/notes", mine?.token, ref.via ?: mine?.key, cursor) { put("userId", ref.id) }
    }

    override suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> {
        val mine = a?.takeIf { it.host == ref.host && it.network == ref.network }
        val list = api(ref.host, "users/${if (following) "following" else "followers"}", mine?.token) { put("userId", ref.id); put("limit", 100); cursor?.let { put("untilId", it) } }.list
        return list.mapNotNull { it[if (following) "followee" else "follower"]?.let { u -> misskeyPerson(u, ref.host, mine?.key) } } to list.lastOrNull()?.get("id").str
    }

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?) = page(host, "notes/search", a?.token, a?.key, cursor) { put("query", q) }

    override suspend fun searchPeople(host: String, a: Account?, q: String) =
        api(host, "users/search", a?.token) { put("query", q); put("limit", 20) }.list.map { misskeyPerson(it, host, a?.key) }

    override suspend fun notifications(a: Account, older: Notice?): List<Notice> {
        val oldId = older?.id?.removePrefix(a.key + ":")
        return api(a.host, "i/notifications", a.token) { put("limit", 30); oldId?.let { put("untilId", it) } }.list.map { n ->
            val note = n["note"]?.let { misskeyPost(it, a.host, a.key) }
            val kind = when (n["type"].str) {
                "reply" -> NoticeKind.Reply
                "mention", "quote" -> NoticeKind.Mention
                "renote" -> NoticeKind.Repost
                "reaction" -> NoticeKind.Reaction
                "follow", "receiveFollowRequest", "followRequestAccepted" -> NoticeKind.Follow
                else -> NoticeKind.Other
            }
            Notice("${a.key}:${n["id"].str}", Network.Misskey, kind, n["user"]?.let { misskeyPerson(it, a.host, a.key) }, note?.text.orEmpty(), time(n["createdAt"].str), note)
        }
    }

    // ---------- publishing ----------

    internal suspend fun upload(a: Account, bytes: ByteArray, comment: String = ""): String =
        Req("https://${a.host}/api/drive/files/create").post(Body.Multipart(listOf("i" to a.token, "comment" to comment), listOf(FilePart("file", "image.jpg", Upload("image/jpeg", bytes))))).fetch()["id"].str!!

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? {
        val ids = d.images.map { img -> upload(a, img.bytes, img.alt) }
        val options = d.poll?.options?.filter { it.isNotBlank() }.orEmpty()
        val quote = d.quote?.let { idOn(a, it) }
        val note = api(a.host, "notes/create", a.token) {
            if (d.text.isNotBlank()) put("text", d.text)
            d.cw?.takeIf { it.isNotBlank() }?.let { put("cw", it) }
            reply?.let { put("replyId", it) }
            quote?.let { put("renoteId", it) }
            if (ids.isNotEmpty()) putJsonArray("fileIds") { ids.forEach { add(JsonPrimitive(it)) } }
            if (options.isNotEmpty()) putJsonObject("poll") {
                putJsonArray("choices") { options.forEach { add(JsonPrimitive(it)) } }
                put("multiple", d.poll!!.multiple)
                put("expiredAfter", d.poll.hours * 3_600_000L)
            }
        }["createdNote"]
        return Social.posted(a, note["id"].str, d)
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) {
        val id = idOn(a, p)
        api(a.host, "notes/update", a.token) { put("noteId", id); put("text", d.text); d.cw?.let { put("cw", it) } }
    }

    // ---------- Discover ----------

    override val showcaseTitle get() = "Channels"

    private fun channel(c: JsonElement, h: String) = Showcase(
        Network.Misskey, "channel", c["id"].str.orEmpty(), h, c["name"].str.orEmpty(),
        listOfNotNull(c["usersCount"].int?.let { "${compact(it)} members" }, h).joinToString(" · "), c["bannerUrl"].str,
    )

    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val a = b.account
        val h = a?.host ?: Browse.host(Network.Misskey)
        val tags = b.tags()
        val posts = b.posts()
        val people = b.soon(emptyList()) {
            api(h, "users", a?.token) { put("sort", "+follower"); put("origin", "combined"); put("limit", 15) }.list.map { misskeyPerson(it, h, a?.key) }
        }
        val channels = b.soon(emptyList()) { api(h, "channels/featured", a?.token).list.map { channel(it, h) } }
        b.waves { s ->
            runCatching { posts += Discover.trendingOn(Network.Misskey, s, a) }
            runCatching { Discover.countTags(tags, api(s, "hashtags/trend").list, "tag") { it["usersCount"].int ?: 0 } }
        }
        return { DiscoverPage(Discover.topTags(tags, Network.Misskey, "people"), people.get(), channels.get(), posts = Discover.mergeTrending(posts.toList()).take(Discover.MAX_POSTS), next = TIMELINE) }
    }

    override suspend fun trending(host: String, a: Account?) = api(host, "notes/featured", a?.token) { put("limit", 20) }.list.map { misskeyPost(it, host, a?.key) }

    override suspend fun searchShowcases(host: String, a: Account?, q: String) =
        api(host, "channels/search", a?.token) { put("query", q); put("limit", 20) }.list.map { channel(it, host) }

    override suspend fun showcasePosts(s: Showcase, a: Account?, cursor: String?) =
        page(s.host, "channels/timeline", a.on(s.host)?.token, a?.key, cursor) { put("channelId", s.param) }

    /** Channels are local to their server. */
    override suspend fun pinnable(s: Showcase, a: Account) = if (a.host == s.host) FeedSource(a.key, s.network, "channel", s.param, s.title, s.subtitle) else null
}

/** Reports, blocks, mutes, muted words and muted servers, all set on the account. */
object MisskeyModeration : ModerationPart {
    // The server fetches anyone on the fediverse, so it can block them.
    override val blocksAnywhere get() = true

    override val canBlockServer get() = true
    override val canMuteWords get() = true

    private suspend fun id(a: Account, x: Target) = MisskeyClient.userId(a, x.fullHandle, x.authorId.takeIf { x.host == a.host })
    private suspend fun me(a: Account) = MisskeyClient.api(a.host, "i", a.token)

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        val user = id(a, x)
        MisskeyClient.api(a.host, "users/report-abuse", a.token) { put("userId", user); put("comment", listOfNotNull(text, x.post?.url).joinToString("\n")) }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) { val user = id(a, x); MisskeyClient.api(a.host, "blocking/${if (on) "create" else "delete"}", a.token) { put("userId", user) } }

    override suspend fun mute(a: Account, x: Target, on: Boolean) { val user = id(a, x); MisskeyClient.api(a.host, "mute/${if (on) "create" else "delete"}", a.token) { put("userId", user) } }

    override suspend fun muteWord(a: Account, word: String, on: Boolean) {
        val current = me(a)["mutedWords"].list.filterNot { w -> w.list.singleOrNull()?.str.equals(word, ignoreCase = true) }
        MisskeyClient.api(a.host, "i/update", a.token) { put("mutedWords", JsonArray(current.filterNotNull() + if (on) listOf(buildJsonArray { add(JsonPrimitive(word)) }) else emptyList())) }
    }

    override suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        val current = me(a)["mutedInstances"].list.mapNotNull { it.str }
        val next = if (on) (current + domain).distinct() else current - domain
        MisskeyClient.api(a.host, "i/update", a.token) { putJsonArray("mutedInstances") { next.forEach { add(JsonPrimitive(it)) } } }
    }

    override suspend fun blocks(a: Account): List<BlockEntry> {
        fun user(u: JsonElement?) = (u["name"].str?.ifBlank { null } ?: u["username"].str.orEmpty()) to "@${u["username"].str}${u["host"].str?.let { "@$it" } ?: ""}"
        return MisskeyClient.api(a.host, "blocking/list", a.token) { put("limit", 100) }.list.map { b ->
            val (name, handle) = user(b["blockee"])
            BlockEntry(BlockKind.Blocked, name, handle) { MisskeyClient.api(a.host, "blocking/delete", a.token) { put("userId", b["blockeeId"].str) } }
        } + MisskeyClient.api(a.host, "mute/list", a.token) { put("limit", 100) }.list.map { m ->
            val (name, handle) = user(m["mutee"])
            BlockEntry(BlockKind.Muted, name, handle) { MisskeyClient.api(a.host, "mute/delete", a.token) { put("userId", m["muteeId"].str) } }
        } + me(a)["mutedInstances"].list.mapNotNull { it.str }.map { d ->
            BlockEntry(BlockKind.Server, d, "") { blockServer(a, d, false) }
        }
    }

    /** Blocks, mutes, muted words (hard mutes too), muted servers and renote mutes. */
    override suspend fun synced(a: Account): AccountBlocks {
        fun user(u: JsonElement?) = "${u["username"].str}@${u["host"].str ?: a.host}".lowercase()
        /** Every page of a Misskey list, newest first (untilId paging). */
        suspend fun all(path: String, key: String): List<JsonElement> {
            val out = mutableListOf<JsonElement>()
            var until: String? = null
            repeat(AccountSync.PAGES) {
                val page = MisskeyClient.api(a.host, path, a.token) { put("limit", 100); until?.let { put("untilId", it) } }.list
                page.mapNotNullTo(out) { it[key] }
                until = page.lastOrNull()?.get("id")?.str ?: return out
                if (page.size < 100) return out
            }
            return out
        }
        val people = (all("blocking/list", "blockee") + all("mute/list", "mutee")).mapTo(HashSet()) { user(it) }
        val me = me(a)
        // Each muted word is a list of words that must all appear, or a "/regex/flags" string. Hard mutes too.
        val words = (me["mutedWords"].list + me["hardMutedWords"].list).mapNotNull { w ->
            w.str?.let { s -> slashPattern.find(s)?.groupValues?.get(1)?.let { listOf(it) } }
                ?: w.list.mapNotNull { it.str?.takeIf { s -> s.isNotBlank() }?.let { s -> Regex.escape(s) } }.takeIf { it.isNotEmpty() }
        }
        val servers = me["mutedInstances"].list.mapNotNullTo(HashSet()) { it.str?.lowercase() }
        // Renote mutes: their own notes still show, what they renote doesn't.
        val reposters = runCatching { all("renote-mute/list", "mutee").mapTo(HashSet()) { user(it) } }.getOrDefault(emptySet())
        return AccountBlocks(people = people, servers = servers, words = words, reposters = reposters)
    }
}

object MisskeyLists : ListsPart {
    override suspend fun lists(a: Account) = MisskeyClient.api(a.host, "users/lists/list", a.token).list.map { UserList(it["id"].str.orEmpty(), it["name"].str.orEmpty()) }
    override suspend fun create(a: Account, title: String) { MisskeyClient.api(a.host, "users/lists/create", a.token) { put("name", title) } }
    override suspend fun delete(a: Account, l: UserList) { MisskeyClient.api(a.host, "users/lists/delete", a.token) { put("listId", l.id) } }

    override suspend fun members(a: Account, l: UserList): List<Pair<Person, String>> {
        val ids = MisskeyClient.api(a.host, "users/lists/show", a.token) { put("listId", l.id) }["userIds"].list.mapNotNull { it.str }
        return if (ids.isEmpty()) emptyList() else MisskeyClient.api(a.host, "users/show", a.token) { putJsonArray("userIds") { ids.forEach { add(JsonPrimitive(it)) } } }
            .list.map { misskeyPerson(it, a.host, a.key).let { p -> p to p.id } }
    }

    override suspend fun add(a: Account, l: UserList, person: Person) { MisskeyClient.api(a.host, "users/lists/push", a.token) { put("listId", l.id); put("userId", person.id) } }
    override suspend fun remove(a: Account, l: UserList, memberRef: String) { MisskeyClient.api(a.host, "users/lists/pull", a.token) { put("listId", l.id); put("userId", memberRef) } }
}

/** Misskey's chat (2025), falling back to the older messaging API on servers that still have it. */
object MisskeyMessages : MessagesPart {
    private suspend fun either(a: Account, new: String, old: String, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        runCatching { MisskeyClient.api(a.host, new, a.token, body) }.getOrElse { MisskeyClient.api(a.host, old, a.token, body) }

    /** Misskey's history is one list (the latest message with each person, up to 100); it has no further pages. */
    override suspend fun conversations(a: Account, cursor: String?) = Chunk(either(a, "chat/history", "messaging/history") { put("limit", 100) }.list.mapNotNull { m ->
        val other: JsonElement = (if (m["fromUserId"].str == a.extra) m["toUser"] else m["fromUser"]) ?: return@mapNotNull null
        Conversation(a.key, Network.Misskey, other["id"].str.orEmpty(), listOf(misskeyPerson(other, a.host, a.key)), m["text"].str.orEmpty(), time(m["createdAt"].str),
            !m["isRead"].bool && m["fromUserId"].str != a.extra)
    }, null)

    override suspend fun messages(a: Account, c: Conversation, cursor: String?): Chunk<Message> {
        val body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = { put("userId", c.ref); put("limit", 100); cursor?.let { put("untilId", it) } }
        val list = runCatching { MisskeyClient.api(a.host, "chat/messages/user-timeline", a.token, body) }
            .getOrElse { MisskeyClient.api(a.host, "messaging/messages", a.token, body) }.list
        val msgs = list.map { m -> Message(m["id"].str.orEmpty(), m["fromUserId"].str != c.ref, m["text"].str.orEmpty(), time(m["createdAt"].str)) }.sortedBy { it.at }
        return Chunk(msgs, msgs.firstOrNull()?.id?.takeIf { list.size >= 100 })
    }

    override suspend fun send(a: Account, c: Conversation, text: String) {
        runCatching { MisskeyClient.api(a.host, "chat/messages/create-to-user", a.token) { put("toUserId", c.ref); put("text", text) } }
            .getOrElse { MisskeyClient.api(a.host, "messaging/messages/create", a.token) { put("userId", c.ref); put("text", text) } }
    }

    override suspend fun start(a: Account, person: Person) = Conversation(
        a.key, Network.Misskey, MisskeyClient.userId(a, person.handle, person.id.takeIf { person.host == a.host }), listOf(person), "", kotlin.time.Clock.System.now(), false,
    )
}

/** Groups and communities from elsewhere are accounts a Misskey account follows. */
object MisskeyGroups : GroupsPart {
    private suspend fun id(a: Account, s: Showcase): String {
        val id = if (s.kind == "group") MisskeyClient.api(a.host, "ap/show", a.token) { put("uri", s.param) }["object"]["id"].str
            else Groups.lemmyName(s).split('@').let { (user, host) -> MisskeyClient.api(a.host, "users/show", a.token) { put("username", user); put("host", host) }["id"].str }
        return id ?: error("${a.host} couldn't find ${s.title}.")
    }

    override suspend fun joined(a: Account, s: Showcase) = id(a, s).let { user -> MisskeyClient.api(a.host, "users/relation", a.token) { put("userId", user) } }.let {
        if (it["isFollowing"].bool) Groups.Joined.Yes else if (it["hasPendingFollowRequestFromYou"].bool) Groups.Joined.Requested else Groups.Joined.No
    }

    override suspend fun join(a: Account, s: Showcase, on: Boolean): Groups.Joined {
        val user = id(a, s)
        MisskeyClient.api(a.host, "following/${if (on) "create" else "delete"}", a.token) { put("userId", user) }
        return if (on) Groups.Joined.Yes else Groups.Joined.No
    }
}

object MisskeyAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) { MisskeyClient.api(a.host, "i/update", a.token) { put("name", name); put("description", bio) } }

    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        if (avatar == null && banner == null) return
        val av = avatar?.let { MisskeyClient.upload(a, it) }
        val bn = banner?.let { MisskeyClient.upload(a, it) }
        MisskeyClient.api(a.host, "i/update", a.token) { av?.let { put("avatarId", it) }; bn?.let { put("bannerId", it) } }
    }

    override suspend fun followRequests(a: Account) =
        MisskeyClient.api(a.host, "following/requests/list", a.token) { put("limit", 100) }.list.mapNotNull { r -> r["follower"]?.let { misskeyPerson(it, a.host, a.key) } }

    override suspend fun answer(a: Account, person: Person, accept: Boolean) {
        MisskeyClient.api(a.host, "following/requests/${if (accept) "accept" else "reject"}", a.token) { put("userId", person.id) }
    }
}

/** MiAuth: the session id doubles as the state check. */
object MisskeySignIn : SignInPart {
    private val permissions = listOf(
        "read:account", "write:account", "write:notes", "read:notifications", "write:reactions", "read:following", "write:following",
        "write:drive", "read:blocks", "write:blocks", "read:mutes", "write:mutes", "write:report-abuse", "read:favorites", "write:favorites",
        "write:votes", "read:chat", "write:chat", "read:messaging", "write:messaging", "read:channels",
    )

    override val browser get() = true

    override suspend fun authorizeUrl(host: String, store: PendingStore): String {
        val session = newState()
        store.pending = PendingAuth(Network.Misskey, host, session)
        return "https://$host/miauth/$session?" + query("name" to "Hiroba", "callback" to REDIRECT_URI, "permission" to permissions.joinToString(","))
    }

    override suspend fun finish(params: io.ktor.http.Parameters, p: PendingAuth): Account {
        require(params["session"] == p.state) { "That sign-in link doesn't match. Start again." }
        val r = MisskeyClient.api(p.host, "miauth/${p.state}/check")
        require(r["ok"].bool) { "${p.host} didn't approve the sign-in." }
        return Account(Network.Misskey, p.host, "@${r["user"]["username"].str}@${p.host}", r["token"].str!!, extra = r["user"]["id"].str)
    }
}

/** Misskey's own server list plus its forks' servers from FediDB. */
object MisskeyDirectory : DirectoryPart {
    override val software = setOf("misskey", "sharkey", "firefish", "iceshrimp", "cherrypick", "foundkey", "calckey")
    override val bigServers = listOf("misskey.io", "misskey.design", "sharkey.team")
    override fun defaultServer(lang: String) = mapOf("ja" to "misskey.io", "de" to "misskey.de")[lang] ?: "misskey.social"

    /** Forks that keep Misskey's API, by their FediDB name, with how many pages of 40 to read. */
    private val forks = listOf("sharkey" to 3, "iceshrimp" to 1, "cherrypick" to 1, "firefish" to 1, "catodon" to 1, "foundkey" to 1)

    override suspend fun servers(): List<ServerInfo> {
        val own = Req("https://instanceapp.misskey.page/instances.json").fetch()["instancesInfos"].list
            .filter { it["isAlive"].bool }
            .sortedByDescending { it["value"].float ?: 0f }
            .take(150)
            .map {
                val host = it["url"].str.orEmpty()
                ServerInfo(Network.Misskey, host, it["name"].str ?: host, it["description"].str.orEmpty(), it["nodeinfo"]["usage"]["users"]["total"].int,
                    it["nodeinfo"]["openRegistrations"].str?.toBooleanStrictOrNull(), false,
                    if (it["banner"].bool) "https://instanceapp.misskey.page/instance-banners/$host.webp" else null, it["langs"].list.mapNotNull { l -> l.str }, software = "Misskey")
            }
        return (own + forks.flatMap { (slug, pages) -> Servers.forkServers(slug, pages) }).distinctBy { it.domain }.sortedByDescending { it.users ?: 0 }
    }

    override suspend fun details(host: String): ServerDetails {
        val m = MisskeyClient.api(host, "meta") { put("detail", true) }
        val users = runCatching { MisskeyClient.api(host, "stats")["originalUsersCount"].int }.getOrNull()
        return ServerDetails(
            ServerInfo(Network.Misskey, host, m["name"].str ?: host, m["description"].str.orEmpty(), users, !m["disableRegistration"].bool, false, m["bannerUrl"].str),
            about = m["description"].str.orEmpty(), rules = m["serverRules"].list.mapNotNull { it.str },
            admin = m["maintainerName"].str, contact = m["maintainerEmail"].str, version = m["version"].str,
            emailRequired = m["emailRequiredForSignup"].bool,
        )
    }

    override fun signUpPage(host: String) = "https://$host/"
}

/** Misskey's own push registration (sw/register), the one its web app uses. */
object MisskeyPush : PushPart {
    override suspend fun subscribe(a: Account, endpoint: String, keys: PushKeys) {
        MisskeyClient.api(a.host, "sw/register", a.token) { put("endpoint", endpoint); put("auth", keys.auth); put("publickey", keys.p256dh); put("sendReadMessage", false) }
    }

    override suspend fun unsubscribe(a: Account, endpoint: String) {
        MisskeyClient.api(a.host, "sw/unregister", a.token) { put("endpoint", endpoint) }
    }
}

/** Misskey's streaming: the main channel sends "notification" events. */
object MisskeyStream : StreamPart {
    override suspend fun notices(a: Account, onNotice: suspend () -> Unit) {
        httpClient.webSocket("wss://${a.host}/streaming?i=${enc(a.token)}") {
            send(io.ktor.websocket.Frame.Text("""{"type":"connect","body":{"channel":"main","id":"main"}}"""))
            for (f in incoming) {
                if (f !is io.ktor.websocket.Frame.Text) continue
                val e = runCatching { json.parseToJsonElement(f.readText()) }.getOrNull() ?: continue
                if (e["type"].str == "channel" && e["body"]["type"].str == "notification") onNotice()
            }
        }
    }
}

// Compiled once, not on every call.
private val slashPattern = Regex("^/(.+)/([a-z]*)$")

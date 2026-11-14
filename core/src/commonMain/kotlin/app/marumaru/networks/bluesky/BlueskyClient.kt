package app.marumaru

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
 * Bluesky (AT Protocol). Signed in, requests go to your own PDS with your token (so results carry your likes and
 * follows); signed out, to the public AppView. Posts and people are addressed by AT URIs and DIDs, the same on every server.
 */
object BlueskyClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val moderation get() = BlueskyModeration
    override val lists get() = BlueskyLists
    override val messages get() = BlueskyMessages
    override val account get() = BlueskyAccount
    override val signIn get() = BlueskySignIn
    override val directory get() = BlueskyDirectory
    override val federation get() = Federation.AtProtocol
    override val renews get() = true

    private val caps = Capabilities(charLimit = 300, nativeQuotes = true, bookmarks = true, threads = true, connections = true)
    override fun capabilities(a: Account?) = caps

    private const val PUBLIC = "https://public.api.bsky.app"
    private const val WHATS_HOT = "at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot"

    /** [block] with the base URL and token: [a]'s PDS signed in, the public AppView otherwise. */
    internal suspend fun <T> xrpc(a: Account?, block: suspend (base: String, token: String?) -> T): T =
        if (a == null) block(PUBLIC, null) else Session.withToken(a) { t -> block("https://${a.host}", t) }

    internal suspend fun get(a: Account?, path: String) = xrpc(a) { base, t -> Req("$base/xrpc/$path").fetch(t) }

    private fun Account?.bsky() = this?.takeIf { it.network == Network.Bluesky }

    /** A feed page: the server hands back an opaque cursor. [keep] drops items (replies Bluesky's own Following hides). */
    internal suspend fun page(a: Account?, path: String, via: String?, cursor: String?, keep: (JsonElement) -> Boolean = { true }): Page {
        val r = get(a, Paged.join(path, cursor?.let { "cursor=${enc(it)}" }))
        val feed = r["feed"].list
        return Page(feed.filter(keep).map { blueskyPost(it, via) }, r["cursor"].str?.takeIf { feed.isNotEmpty() })
    }

    // ---------- records ----------

    internal suspend fun create(a: Account, t: String, collection: String, record: JsonObject): JsonElement =
        Req("https://${a.host}/xrpc/com.atproto.repo.createRecord").post(jsonBody(buildJsonObject {
            put("repo", a.extra)
            put("collection", collection)
            put("record", JsonObject(record + mapOf("\$type" to JsonPrimitive(collection), "createdAt" to JsonPrimitive(kotlin.time.Clock.System.now().toString()))))
        })).fetch(t)

    internal suspend fun deleteRecord(a: Account, t: String, uri: String) =
        Req("https://${a.host}/xrpc/com.atproto.repo.deleteRecord").post(jsonBody(buildJsonObject {
            put("repo", a.extra); put("collection", uri.split('/').dropLast(1).last()); put("rkey", uri.substringAfterLast('/'))
        })).fetch(t)

    internal suspend fun putRecord(a: Account, t: String, collection: String, rkey: String, record: JsonObject) =
        Req("https://${a.host}/xrpc/com.atproto.repo.putRecord").post(jsonBody(buildJsonObject {
            put("repo", a.extra); put("collection", collection); put("rkey", rkey); put("record", record)
        })).fetch(t)

    internal suspend fun getRecord(a: Account, t: String, collection: String, rkey: String): JsonObject? = unlessMissing {
        Req("https://${a.host}/xrpc/com.atproto.repo.getRecord?${query("repo" to a.extra.orEmpty(), "collection" to collection, "rkey" to rkey)}").fetch(t)["value"] as? JsonObject
    }

    // ---------- people and posts ----------

    /** Every Bluesky server sees the same posts by the same AT URI. */
    override suspend fun resolvePost(a: Account, p: Post) = p.nativeId

    override suspend fun findPerson(host: String, handle: String, via: String?) = ProfileRef(Network.Bluesky, "bsky.app", handle.removePrefix("@"), via)

    override suspend fun like(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        if (on) {
            val r = create(a, t, "app.bsky.feed.like", buildJsonObject { putJsonObject("subject") { put("uri", p.nativeId); put("cid", p.cid) } })
            p.copy(liked = true, likeRef = r["uri"].str)
        } else {
            p.likeRef?.let { deleteRecord(a, t, it) }
            p.copy(liked = false, likeRef = null)
        }
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        if (on) {
            val r = create(a, t, "app.bsky.feed.repost", buildJsonObject { putJsonObject("subject") { put("uri", p.nativeId); put("cid", p.cid) } })
            p.copy(reposted = true, repostRef = r["uri"].str)
        } else {
            deleteRecord(a, t, p.repostRef ?: error("Refresh the feed, then try again."))
            p.copy(reposted = false, repostRef = null)
        }
    }

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = Session.withToken(a) { t ->
        if (on) {
            val r = create(a, t, "app.bsky.graph.follow", buildJsonObject { put("subject", person.id) })
            person.copy(isFollowing = true, followRef = r["uri"].str)
        } else {
            person.followRef?.let { deleteRecord(a, t, it) }
            person.copy(isFollowing = false, followRef = null)
        }
    }

    // ---------- feeds ----------

    /** Like Bluesky's own Following feed: a reply shows only when you follow who it answers (or it's to you, or a self-thread). */
    override suspend fun home(a: Account, cursor: String?) = page(a, "app.bsky.feed.getTimeline?limit=30", a.key, cursor) { item ->
        val parent = item["reply"]["parent"]["author"] ?: return@page true
        val did = parent["did"].str
        did == a.extra || did == item["post"]["author"]["did"].str || parent["viewer"]["following"] != null
    }

    override suspend fun popular(host: String, a: Account?, cursor: String?) = page(a.bsky(), "app.bsky.feed.getFeed?feed=$WHATS_HOT&limit=30", a.bsky()?.key, cursor)

    /** Bluesky isn't made of servers with their own timelines. */
    override suspend fun local(host: String, a: Account?, cursor: String?) = Page(emptyList(), null)

    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?): Page {
        val r = get(a.bsky(), "app.bsky.feed.searchPosts?${query("q" to "#$tag", "limit" to "30", "sort" to "latest")}" + (cursor?.let { "&cursor=${enc(it)}" } ?: ""))
        val posts = r["posts"].list.map { blueskyPost(it, a.bsky()?.key) }
        return Page(posts, r["cursor"].str?.takeIf { posts.isNotEmpty() })
    }

    override suspend fun feeds(a: Account): List<FeedSource> {
        fun src(kind: String, param: String, title: String, subtitle: String) = FeedSource(a.key, Network.Bluesky, kind, param, title, subtitle)
        val prefs = get(a, "app.bsky.actor.getPreferences")["preferences"].list
        val saved = prefs.firstOrNull { it["\$type"].str == "app.bsky.actor.defs#savedFeedsPrefV2" }["items"].list
        val feedUris = saved.filter { it["type"].str == "feed" }.mapNotNull { it["value"].str }
        val listUris = saved.filter { it["type"].str == "list" }.mapNotNull { it["value"].str }
        val feeds = if (feedUris.isEmpty()) emptyList() else get(a, "app.bsky.feed.getFeedGenerators?" + feedUris.joinToString("&") { "feeds=${enc(it)}" })["feeds"].list
            .map { src("feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(), "Saved feed by @${it["creator"]["handle"].str}") }
        val lists = listUris.mapNotNull { uri ->
            runCatching { get(a, "app.bsky.graph.getList?${query("list" to uri, "limit" to "1")}")["list"]["name"].str }.getOrNull()?.let { src("list", uri, it, "Your list") }
        }
        val popular = get(a, "app.bsky.unspecced.getPopularFeedGenerators?limit=15")["feeds"].list
            .map { src("feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(), "Popular feed by @${it["creator"]["handle"].str}") }
        return (feeds + lists + popular).distinctBy { it.key }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?): Page {
        val path = if (f.kind == "list") "app.bsky.feed.getListFeed?${query("list" to f.param, "limit" to "30")}" else "app.bsky.feed.getFeed?${query("feed" to f.param, "limit" to "30")}"
        return page(a, path, a.key, cursor)
    }

    /** Custom feeds matching [q], by popularity, as feeds [a] can pin. */
    suspend fun searchFeeds(a: Account, q: String): List<FeedSource> =
        get(null, "app.bsky.unspecced.getPopularFeedGenerators?${query("query" to q, "limit" to "30")}")["feeds"].list.map {
            FeedSource(a.key, Network.Bluesky, "feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(),
                listOfNotNull("by @${it["creator"]["handle"].str}", it["likeCount"].int?.let { n -> "${compact(n)} likes" }).joinToString(" · "))
        }

    override suspend fun ownId(a: Account) = a.extra ?: a.handle.removePrefix("@")
    override fun profileHost(a: Account) = "bsky.app"

    // ---------- your posts ----------

    override suspend fun delete(a: Account, p: Post) { Session.withToken(a) { t -> deleteRecord(a, t, p.nativeId) } }

    /** Hides [reply] under your post [root] for everyone (threadgate `hiddenReplies`). */
    override suspend fun removeReply(a: Account, root: Post, reply: Post): Boolean = Session.withToken(a) { t ->
        val rkey = root.nativeId.substringAfterLast('/')
        val old = getRecord(a, t, "app.bsky.feed.threadgate", rkey)
        val hidden = (old?.get("hiddenReplies").list.mapNotNull { it.str } + reply.nativeId).distinct()
        // No "allow" in a new gate means anyone can still reply; an existing gate keeps its own.
        val record = JsonObject(
            (old ?: emptyMap()) + mapOf(
                "\$type" to JsonPrimitive("app.bsky.feed.threadgate"),
                "post" to JsonPrimitive(root.nativeId),
                "createdAt" to (old?.get("createdAt") ?: JsonPrimitive(kotlin.time.Clock.System.now().toString())),
                "hiddenReplies" to JsonArray(hidden.map { JsonPrimitive(it) }),
            ),
        )
        putRecord(a, t, "app.bsky.feed.threadgate", rkey, record)
        true
    }

    override suspend fun bookmark(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        if (on) Req("https://${a.host}/xrpc/app.bsky.bookmark.createBookmark").post(jsonBody(buildJsonObject { put("uri", p.nativeId); put("cid", p.cid) })).fetch(t)
        else Req("https://${a.host}/xrpc/app.bsky.bookmark.deleteBookmark").post(jsonBody(buildJsonObject { put("uri", p.nativeId) })).fetch(t)
        p.copy(bookmarked = on)
    }

    override suspend fun bookmarks(a: Account): List<Post> =
        get(a, "app.bsky.bookmark.getBookmarks?limit=50")["bookmarks"].list.mapNotNull { b -> b["item"]?.takeIf { it["uri"] != null && it["author"] != null }?.let { blueskyPost(it, a.key) } }

    // ---------- threads and people ----------

    private val postLink = Regex("""^https://bsky\.app/profile/([^/]+)/post/([^/?#]+)""")

    override fun isPostLink(url: String) = postLink.containsMatchIn(url)

    override suspend fun postFromLink(url: String): Post? {
        val m = postLink.find(url) ?: return null
        val actor = m.groupValues[1]
        val did = if (actor.startsWith("did:")) actor else get(null, "com.atproto.identity.resolveHandle?${query("handle" to actor)}")["did"].str ?: return null
        val p = get(null, "app.bsky.feed.getPosts?${query("uris" to "at://$did/app.bsky.feed.post/${m.groupValues[2]}")}")["posts"][0] ?: return null
        return blueskyPost(p, null)
    }

    override suspend fun thread(p: Post, a: Account?): Thread {
        val node = get(a.bsky(), "app.bsky.feed.getPostThread?${query("uri" to p.nativeId, "depth" to "6", "parentHeight" to "10")}")["thread"]
        val ancestors = generateSequence(node["parent"]) { it["parent"] }.mapNotNull { n -> n["post"]?.let { blueskyPost(it, p.via) } }.toList().reversed()
        val replies = mutableListOf<Pair<Post, Int>>()
        fun walk(n: JsonElement?, d: Int) {
            n["replies"].list.forEach { r -> r["post"]?.let { replies += blueskyPost(it, p.via) to d; walk(r, d + 1) } }
        }
        walk(node, 1)
        return Thread(ancestors, node["post"]?.let { blueskyPost(it, p.via) } ?: p, replies)
    }

    /** The thread call returns the replies at once. */
    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?) = emptyList<Pair<Post, Int>>() to null

    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile = coroutineScope {
        val bsky = a.bsky()
        val person = async(Dispatchers.IO) { blueskyPerson(get(bsky, "app.bsky.actor.getProfile?${query("actor" to ref.id)}"), bsky?.key) }
        val posts = async(Dispatchers.IO) { if (!withPosts) Page(emptyList(), null) else profilePosts(ref, a, null) }
        Profile(person.await(), posts.await().posts, posts.await().next)
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?) =
        page(a.bsky(), "app.bsky.feed.getAuthorFeed?${query("actor" to ref.id, "limit" to "30", "filter" to "posts_no_replies")}", a.bsky()?.key, cursor)

    override suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> {
        val bsky = a.bsky()
        val r = get(bsky, "app.bsky.graph.${if (following) "getFollows" else "getFollowers"}?" +
            query(*listOfNotNull("actor" to ref.id, "limit" to "100", cursor?.let { "cursor" to it }).toTypedArray()))
        return r[if (following) "follows" else "followers"].list.map { blueskyPerson(it, bsky?.key) } to r["cursor"].str
    }

    /** Post search is closed to signed-out apps. */
    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        val me = a.bsky() ?: return Page(emptyList(), null)
        val r = get(me, "app.bsky.feed.searchPosts?${query("q" to q, "limit" to "25")}" + (cursor?.let { c -> "&cursor=${enc(c)}" } ?: ""))
        val posts = r["posts"].list
        return Page(posts.map { blueskyPost(it, me.key) }, r["cursor"].str?.takeIf { posts.isNotEmpty() })
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String) =
        get(a.bsky(), "app.bsky.actor.searchActors?${query("q" to q, "limit" to "20")}")["actors"].list.map { blueskyPerson(it, a.bsky()?.key) }

    override suspend fun notifications(a: Account, older: Notice?): List<Notice> {
        val items = get(a, "app.bsky.notification.listNotifications?limit=30" + (older?.let { "&cursor=${enc(it.at.toString())}" } ?: ""))["notifications"].list
        val subjects = items.mapNotNull { it["reasonSubject"].str }.distinct().take(25)
        val posts = if (subjects.isEmpty()) emptyMap() else
            get(a, "app.bsky.feed.getPosts?" + subjects.joinToString("&") { "uris=${enc(it)}" })["posts"].list.map { blueskyPost(it, a.key) }.associateBy { it.nativeId }
        return items.map { n ->
            val reason = n["reason"].str
            val kind = when (reason) {
                "like" -> NoticeKind.Reaction
                "repost" -> NoticeKind.Repost
                "follow" -> NoticeKind.Follow
                "mention" -> NoticeKind.Mention
                "reply", "quote" -> NoticeKind.Reply
                else -> NoticeKind.Other
            }
            val own = if (reason in setOf("mention", "reply", "quote")) blueskyPost(buildJsonObject { put("post", n) }, a.key) else posts[n["reasonSubject"].str]
            Notice("${a.key}:${n["uri"].str}", Network.Bluesky, kind, blueskyPerson(n["author"]!!, a.key), own?.text.orEmpty(), time(n["indexedAt"].str), own)
        }
    }

    // ---------- publishing ----------

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val blobs = d.images.map { img -> Req("$h/xrpc/com.atproto.repo.uploadBlob").post(img.bytes.toBody("image/jpeg")).fetch(t)["blob"]!! to img.alt }
        // shortcut: Bluesky has no free-text CW; the warning goes in front of the text.
        val text = d.cw?.takeIf { it.isNotBlank() }?.let { "CW: $it\n\n${d.text}" } ?: d.text
        val dids = bskyMentions(text).associateWith { handle -> runCatching { get(null, "com.atproto.identity.resolveHandle?${query("handle" to handle)}")["did"].str }.getOrNull() }
        val facets = bskyFacets(text) { dids[it] }
        val images = if (blobs.isEmpty()) null else buildJsonObject {
            put("\$type", "app.bsky.embed.images")
            putJsonArray("images") { blobs.forEach { (blob, alt) -> add(buildJsonObject { put("image", blob); put("alt", alt) }) } }
        }
        val quoted = d.quote?.let { q -> buildJsonObject { put("uri", q.nativeId); put("cid", q.cid) } }
        val record = buildJsonObject {
            put("text", text)
            if (facets.isNotEmpty()) put("facets", facets)
            put("langs", buildJsonArray { add(JsonPrimitive(d.lang ?: deviceLanguage())) })
            when {
                quoted != null && images != null -> putJsonObject("embed") { put("\$type", "app.bsky.embed.recordWithMedia"); putJsonObject("record") { put("record", quoted) }; put("media", images) }
                quoted != null -> putJsonObject("embed") { put("\$type", "app.bsky.embed.record"); put("record", quoted) }
                images != null -> put("embed", images)
            }
            d.replyTo?.let { parent ->
                val (rootUri, rootCid) = parent.replyRoot ?: (parent.nativeId to parent.cid.orEmpty())
                putJsonObject("reply") {
                    putJsonObject("root") { put("uri", rootUri); put("cid", rootCid) }
                    putJsonObject("parent") { put("uri", parent.nativeId); put("cid", parent.cid) }
                }
            }
        }
        val r = create(a, t, "app.bsky.feed.post", record)
        Social.posted(a, r["uri"].str, d, r["cid"].str)
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) = error("Bluesky posts can't be edited")

    /** Renews an expired session with its refresh token. */
    override suspend fun renew(a: Account): Account {
        val r = Req("https://${a.host}/xrpc/com.atproto.server.refreshSession").post(ByteArray(0).toBody(JSON_TYPE)).fetch(a.refresh)
        return a.copy(token = r["accessJwt"].str ?: error("Bluesky didn't renew the session. Sign in again."), refresh = r["refreshJwt"].str ?: a.refresh)
    }

    // ---------- Discover ----------

    override val showcaseTitle get() = "Popular feeds"

    /** A feed generator view as a showcase. */
    private fun feedShowcase(f: JsonElement) = Showcase(
        Network.Bluesky, "feed", f["uri"].str.orEmpty(), "bsky.app", f["displayName"].str.orEmpty(),
        listOfNotNull("by @${f["creator"]["handle"].str}", f["likeCount"].int?.let { "${compact(it)} likes" }).joinToString(" · "),
        f["avatar"].str,
    )

    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val a = b.account.bsky()
        val trends = b.soon(emptyList()) {
            get(a, "app.bsky.unspecced.getTrends?limit=12")["trends"].list.mapNotNull { t ->
                val name = t["displayName"].str ?: return@mapNotNull null
                // A trend links to its own feed: /profile/<did>/feed/<rkey>
                val feed = t["link"].str?.let { feedPath.find(it) }?.let { m ->
                    Showcase(Network.Bluesky, "feed", "at://${m.groupValues[1]}/app.bsky.feed.generator/${m.groupValues[2]}", "bsky.app", name, "Trending on Bluesky", null)
                }
                Topic(name, t["postCount"].int?.let { "${compact(it)} posts" }, Network.Bluesky, feed)
            }
        }
        val people = b.soon(emptyList()) { get(a, "app.bsky.actor.getSuggestions?limit=15")["actors"].list.map { blueskyPerson(it, a?.key) } }
        val feeds = b.soon(emptyList()) { get(a, "app.bsky.unspecced.getPopularFeedGenerators?limit=15")["feeds"].list.map(::feedShowcase) }
        val first = b.soon(Page(emptyList(), null)) { popular("", a, null) }
        return { DiscoverPage(trends.get(), people.get(), feeds.get(), posts = first.get().posts, next = first.get().next) }
    }

    override suspend fun searchShowcases(host: String, a: Account?, q: String) =
        get(a.bsky(), "app.bsky.unspecced.getPopularFeedGenerators?${query("query" to q, "limit" to "25")}")["feeds"].list.map(::feedShowcase)

    override suspend fun showcasePosts(s: Showcase, a: Account?, cursor: String?) = page(a.bsky(), "app.bsky.feed.getFeed?${query("feed" to s.param, "limit" to "30")}", a.bsky()?.key, cursor)

    override suspend fun pinnable(s: Showcase, a: Account) = FeedSource(a.key, s.network, "feed", s.param, s.title, s.subtitle)
}

/** Reports go to Bluesky's moderation service; blocks are records, mutes and muted words are preferences. */
object BlueskyModeration : ModerationPart {
    override val canMuteWords get() = true

    private const val LABELER = "did:plc:ar7c4by46qjdydhdevvrndac#atproto_labeler"

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        Session.withToken(a) { t ->
            Req("https://${a.host}/xrpc/com.atproto.moderation.createReport").header("atproto-proxy", LABELER).post(jsonBody(buildJsonObject {
                put("reasonType", "com.atproto.moderation.defs#${reason.bluesky}")
                put("reason", comment.trim())
                putJsonObject("subject") {
                    val p = x.post
                    if (p != null) { put("\$type", "com.atproto.repo.strongRef"); put("uri", p.nativeId); put("cid", p.cid) }
                    else { put("\$type", "com.atproto.admin.defs#repoRef"); put("did", x.authorId) }
                }
            })).fetch(t)
        }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) {
        Session.withToken(a) { t ->
            if (on) BlueskyClient.create(a, t, "app.bsky.graph.block", buildJsonObject { put("subject", x.authorId) })
            else BlueskyClient.get(a, "app.bsky.actor.getProfile?${query("actor" to x.authorId)}")["viewer"]["blocking"].str?.let { BlueskyClient.deleteRecord(a, t, it) }
        }
    }

    override suspend fun mute(a: Account, x: Target, on: Boolean) {
        Session.withToken(a) { t -> Req("https://${a.host}/xrpc/app.bsky.graph.${if (on) "muteActor" else "unmuteActor"}").post(jsonBody(buildJsonObject { put("actor", x.authorId) })).fetch(t) }
    }

    override suspend fun muteWord(a: Account, word: String, on: Boolean) {
        Session.withToken(a) { t ->
            val prefs = BlueskyClient.get(a, "app.bsky.actor.getPreferences")["preferences"].list
            val muted = prefs.firstOrNull { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" }
            val items = muted["items"].list.filterNot { it["value"].str.equals(word, ignoreCase = true) } + if (on) listOf(buildJsonObject {
                put("value", word); putJsonArray("targets") { add(JsonPrimitive("content")); add(JsonPrimitive("tag")) }; put("actorTarget", "all")
            }) else emptyList()
            val next = prefs.filterNot { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" } + buildJsonObject {
                put("\$type", "app.bsky.actor.defs#mutedWordsPref"); put("items", JsonArray(items.filterNotNull()))
            }
            Req("https://${a.host}/xrpc/app.bsky.actor.putPreferences").post(jsonBody(buildJsonObject { put("preferences", JsonArray(next.filterNotNull())) })).fetch(t)
        }
    }

    override suspend fun blocks(a: Account): List<BlockEntry> = Session.withToken(a) { t ->
        BlueskyClient.get(a, "app.bsky.graph.getBlocks?limit=100")["blocks"].list.map { p ->
            BlockEntry(BlockKind.Blocked, p["displayName"].str?.ifBlank { null } ?: p["handle"].str.orEmpty(), "@" + p["handle"].str) {
                p["viewer"]["blocking"].str?.let { BlueskyClient.deleteRecord(a, t, it) }
            }
        } + BlueskyClient.get(a, "app.bsky.graph.getMutes?limit=100")["mutes"].list.map { p ->
            BlockEntry(BlockKind.Muted, p["displayName"].str?.ifBlank { null } ?: p["handle"].str.orEmpty(), "@" + p["handle"].str) {
                Req("https://${a.host}/xrpc/app.bsky.graph.unmuteActor").post(jsonBody(buildJsonObject { put("actor", p["did"].str) })).fetch(t)
            }
        }
    }

    /** Blocks, mutes, the moderation lists you subscribed to, and muted words. */
    override suspend fun synced(a: Account): AccountBlocks {
        suspend fun pages(path: String, key: String): List<JsonElement> {
            val out = mutableListOf<JsonElement>()
            var cursor: String? = null
            repeat(AccountSync.PAGES) {
                val page = BlueskyClient.get(a, path + (cursor?.let { "&cursor=${enc(it)}" } ?: ""))
                out += page[key].list
                cursor = page["cursor"].str ?: return out
            }
            return out
        }
        fun person(p: JsonElement?) = listOfNotNull(p["did"].str, p["handle"].str).map { it.lowercase() }
        fun expired(at: String?) = at != null && runCatching { kotlin.time.Instant.parse(at) < kotlin.time.Clock.System.now() }.getOrDefault(false)
        val people = HashSet<String>()
        pages("app.bsky.graph.getBlocks?limit=100", "blocks").forEach { people += person(it) }
        pages("app.bsky.graph.getMutes?limit=100", "mutes").forEach { people += person(it) }
        // Moderation lists you subscribed to, to block or mute everyone on them.
        val lists = runCatching { pages("app.bsky.graph.getListBlocks?limit=100", "lists") + pages("app.bsky.graph.getListMutes?limit=100", "lists") }.getOrDefault(emptyList())
        lists.mapNotNull { it["uri"].str }.distinct().forEach { uri ->
            runCatching { pages("app.bsky.graph.getList?list=${enc(uri)}&limit=100", "items") }.getOrDefault(emptyList()).forEach { people += person(it["subject"]) }
        }
        val words = runCatching {
            BlueskyClient.get(a, "app.bsky.actor.getPreferences")["preferences"].list
                .filter { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" }
                .flatMap { it["items"].list }
                .filter { !expired(it["expiresAt"].str) }
                .mapNotNull { w -> w["value"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it.removePrefix("#"), true)) } }
        }.getOrDefault(emptyList())
        return AccountBlocks(people = people, words = words)
    }
}

/** Curation lists (moderation lists are read by [BlueskyModeration.synced]). */
object BlueskyLists : ListsPart {
    override suspend fun lists(a: Account) = BlueskyClient.get(a, "app.bsky.graph.getLists?${query("actor" to a.extra.orEmpty(), "limit" to "100")}")["lists"].list
        .filter { it["purpose"].str == "app.bsky.graph.defs#curatelist" }
        .map { UserList(it["uri"].str.orEmpty(), it["name"].str.orEmpty()) }

    override suspend fun create(a: Account, title: String) {
        Session.withToken(a) { t -> BlueskyClient.create(a, t, "app.bsky.graph.list", buildJsonObject { put("name", title); put("purpose", "app.bsky.graph.defs#curatelist") }) }
    }

    override suspend fun delete(a: Account, l: UserList) { Session.withToken(a) { t -> BlueskyClient.deleteRecord(a, t, l.id) } }

    /** Each member with the list-item record that removes them. */
    override suspend fun members(a: Account, l: UserList) = BlueskyClient.get(a, "app.bsky.graph.getList?${query("list" to l.id, "limit" to "100")}")["items"].list
        .map { blueskyPerson(it["subject"]!!, a.key) to it["uri"].str.orEmpty() }

    override suspend fun add(a: Account, l: UserList, person: Person) {
        Session.withToken(a) { t -> BlueskyClient.create(a, t, "app.bsky.graph.listitem", buildJsonObject { put("subject", person.id); put("list", l.id) }) }
    }

    override suspend fun remove(a: Account, l: UserList, memberRef: String) { Session.withToken(a) { t -> BlueskyClient.deleteRecord(a, t, memberRef) } }
}

/** Bluesky's chat service, reached through your PDS. */
object BlueskyMessages : MessagesPart {
    private const val CHAT = "did:web:api.bsky.chat#bsky_chat"

    private suspend fun chat(a: Account, path: String) = Session.withToken(a) { t -> Req("https://${a.host}/xrpc/$path").header("atproto-proxy", CHAT).fetch(t) }

    override suspend fun conversations(a: Account, cursor: String?): Chunk<Conversation> = try {
        val r = chat(a, Paged.join("chat.bsky.convo.listConvos?limit=50", cursor?.let { "cursor=${enc(it)}" }))
        Chunk(r["convos"].list.map { c ->
            Conversation(a.key, Network.Bluesky, c["id"].str.orEmpty(), c["members"].list.filter { it["did"].str != a.extra }.map { blueskyPerson(it, a.key) },
                c["lastMessage"]["text"].str.orEmpty(), time(c["lastMessage"]["sentAt"].str), (c["unreadCount"].int ?: 0) > 0)
        }, r["cursor"].str)
    } catch (e: HttpError) {
        if (e.code == 401 || "Bad token scope" in e.body) error("Bluesky messages need an app password with \"Allow access to your direct messages\" turned on.") else throw e
    }

    override suspend fun messages(a: Account, c: Conversation, cursor: String?) =
        chat(a, "chat.bsky.convo.getMessages?${query("convoId" to c.ref, "limit" to "100", *listOfNotNull(cursor?.let { "cursor" to it }).toTypedArray())}").let { r ->
            Chunk(r["messages"].list.map { m ->
                Message(m["id"].str.orEmpty(), m["sender"]["did"].str == a.extra, m["text"].str ?: UserText.Str(Msg.MessageDeleted).resolve(), time(m["sentAt"].str))
            }.reversed(), r["cursor"].str)
        }

    override suspend fun send(a: Account, c: Conversation, text: String) {
        Session.withToken(a) { t ->
            Req("https://${a.host}/xrpc/chat.bsky.convo.sendMessage").header("atproto-proxy", CHAT)
                .post(jsonBody(buildJsonObject { put("convoId", c.ref); putJsonObject("message") { put("text", text) } })).fetch(t)
        }
    }

    override suspend fun start(a: Account, person: Person): Conversation {
        val ref = chat(a, "chat.bsky.convo.getConvoForMembers?${query("members" to person.id)}")["convo"]["id"].str ?: error("Can't message ${person.handle} from ${a.host}.")
        return Conversation(a.key, Network.Bluesky, ref, listOf(person), "", kotlin.time.Clock.System.now(), false)
    }
}

/** Your profile record: only the changed fields are rewritten, so the rest (pictures, pinned post) stays. */
object BlueskyAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) {
        Session.withToken(a) { t ->
            val old = BlueskyClient.getRecord(a, t, "app.bsky.actor.profile", "self") ?: JsonObject(emptyMap())
            BlueskyClient.putRecord(a, t, "app.bsky.actor.profile", "self",
                JsonObject(old + mapOf("\$type" to JsonPrimitive("app.bsky.actor.profile"), "displayName" to JsonPrimitive(name), "description" to JsonPrimitive(bio))))
        }
    }

    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        if (avatar == null && banner == null) return
        Session.withToken(a) { t ->
            suspend fun blob(b: ByteArray) = Req("https://${a.host}/xrpc/com.atproto.repo.uploadBlob").post(b.toBody("image/jpeg")).fetch(t)["blob"]!!
            val old = BlueskyClient.getRecord(a, t, "app.bsky.actor.profile", "self") ?: JsonObject(mapOf("\$type" to JsonPrimitive("app.bsky.actor.profile")))
            val av = avatar?.let { "avatar" to blob(it) }
            val bn = banner?.let { "banner" to blob(it) }
            BlueskyClient.putRecord(a, t, "app.bsky.actor.profile", "self", JsonObject(old + listOfNotNull(av, bn)))
        }
    }
}

/** App passwords, signed in on the account's own PDS so accounts beyond bsky.social work too. */
object BlueskySignIn : SignInPart {
    override suspend fun signIn(host: String, user: String, password: String, code: String?): Account {
        val id = user.trim().removePrefix("@")
        val did = when {
            id.startsWith("did:") -> id
            '@' in id -> null // an email address can't be resolved before sign-in
            else -> BlueskyClient.get(null, "com.atproto.identity.resolveHandle?handle=${enc(id)}")["did"].str
        }
        val doc = when {
            did == null -> null
            did.startsWith("did:plc:") -> Req("https://plc.directory/$did").fetch()
            did.startsWith("did:web:") -> Req("https://${did.removePrefix("did:web:")}/.well-known/did.json").fetch()
            else -> null
        }
        val pds = doc["service"].list.firstOrNull { it["id"].str == "#atproto_pds" }["serviceEndpoint"].str ?: "https://bsky.social"
        val s = Req("${pds.trimEnd('/')}/xrpc/com.atproto.server.createSession").post(jsonBody(buildJsonObject { put("identifier", id); put("password", password) })).fetch()
        return Account(
            Network.Bluesky, cleanHost(pds), "@${s["handle"].str}",
            token = s["accessJwt"].str ?: error("Bluesky didn't start a session."),
            refresh = s["refreshJwt"].str, extra = s["did"].str,
        )
    }
}

/** Bluesky is one network across many servers (PDSes); bsky.social stands for them. */
object BlueskyDirectory : DirectoryPart {
    override val software = emptySet<String>()
    override fun defaultServer(lang: String) = "bsky.social"

    private val main = ServerInfo(Network.Bluesky, "bsky.social", "Bluesky", "The main Bluesky server, run by Bluesky Social PBC. Accounts on other servers (PDSes) sign in the same way.", null, true)

    override suspend fun servers() = listOf(main)
    override suspend fun details(host: String) = ServerDetails(main, "Bluesky is one network across many servers. bsky.social is run by Bluesky Social PBC.", TextFormat.Plain, emptyList(), null, null, null)
    override fun signUpPage(host: String) = "https://bsky.app/"
}

// Compiled once, not on every call.
private val feedPath = Regex("""/profile/([^/]+)/feed/([^/?]+)""")

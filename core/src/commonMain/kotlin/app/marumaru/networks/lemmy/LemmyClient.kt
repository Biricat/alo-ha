package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Lemmy: communities of link and text posts, with threaded comments and votes. */
object LemmyClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this

    private val caps = Capabilities(reposts = false, edits = true, bookmarks = true, search = true, needsTitleAndCommunity = true)
    override fun capabilities(a: Account?) = caps
    override val federation get() = Federation.ActivityPub
    override val moderation get() = LemmyModeration
    override val messages get() = LemmyMessages
    override val groups get() = LemmyGroups
    override val account get() = LemmyAccount
    override val signIn get() = LemmySignIn
    override val directory get() = LemmyDirectory

    override val showcaseTitle get() = "Communities"

    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val a = b.account
        val h = a?.host ?: Browse.host(Network.Lemmy)
        val communities = b.soon(emptyList()) { Req("https://$h/api/v3/community/list?type_=All&sort=TopMonth&limit=20").fetch(a?.token)["communities"].list.map { lemmyCommunity(it, h) } }
        val first = b.soon(Page(emptyList(), null)) { popular(h, a, null) }
        return { DiscoverPage(showcases = communities.get(), posts = first.get().posts, next = first.get().next) }
    }

    override suspend fun searchShowcases(host: String, a: Account?, q: String): List<Showcase> =
        Req("https://$host/api/v3/search?${query("q" to q, "type_" to "Communities", "sort" to "TopAll", "limit" to "20")}").fetch(a?.token)["communities"].list
            .sortedByDescending { it["counts"]["subscribers"].int ?: 0 }.map { lemmyCommunity(it, host) }

    /** A community is either an id on s.host or its name@server (from a post), which any Lemmy server can look up. */
    override suspend fun showcasePosts(s: Showcase, a: Account?, cursor: String?): Page = page(
        s.host, if ('@' in s.param) "community_name=${enc(s.param)}&sort=Hot" else "community_id=${s.param}&sort=Hot",
        a?.token.takeIf { a?.host == s.host }, a?.key, cursor,
    )

    /** A community from another server is found on yours first. */
    override suspend fun pinnable(s: Showcase, a: Account): FeedSource? {
        val id = if (a.host == s.host && '@' !in s.param) s.param
            else Req("https://${a.host}/api/v3/community?${query("name" to s.name.ifBlank { s.param })}").fetch(a.token)["community_view"]["community"]["id"].str
        return id?.let { FeedSource(a.key, s.network, "community", it, s.title, s.subtitle) }
    }

    private val Post.isComment get() = id.startsWith("lemmy-c:")

    override suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef =
        handle.removePrefix("@").let { h -> ProfileRef(Network.Lemmy, host, if ('@' in h) h else "$h@$host", via) }

    private val postLink = Regex("""^https://([^/]+)/post/(\d+)/?$""")

    override fun isPostLink(url: String) = postLink.containsMatchIn(url)

    override suspend fun postFromLink(url: String): Post? {
        val m = postLink.find(url) ?: return null
        return Req("https://${m.groupValues[1]}/api/v3/post?id=${m.groupValues[2]}").fetch()["post_view"]?.let { lemmyPost(it, m.groupValues[1], null) }
    }

    override suspend fun resolvePost(a: Account, p: Post): String {
        val url = p.url ?: error("This post has no link to look up on ${a.host}.")
        return Req("https://${a.host}/api/v3/resolve_object?${query("q" to url)}").fetch(a.token).let { (it["post"]["post"] ?: it["comment"]["comment"])["id"].str }
            ?: error("${a.host} couldn't find this post.")
    }

    /** Votes [p] up (1), down (-1) or takes the vote back (0). */
    suspend fun vote(a: Account, p: Post, score: Int): Post = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v3/${if (p.isComment) "comment" else "post"}/like")
            .post(jsonBody(buildJsonObject { put(if (p.isComment) "comment_id" else "post_id", idOn(a, p).toInt()); put("score", score) })).fetch(t)
        p
    }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post = vote(a, p, if (on) 1 else 0).copy(liked = on)

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = error("${p.sourceName} doesn't have reposts.")

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = error("You can't follow people on ${networkName(a.network, a.host)} from here.")

    override suspend fun home(a: Account, cursor: String?) = Session.withToken(a) { t -> page(a.host, "type_=Subscribed&sort=New", t, a.key, cursor) }

    override suspend fun popular(host: String, a: Account?, cursor: String?) = page(host, "sort=Hot&type_=All", a?.token, a?.key, cursor)

    override suspend fun local(host: String, a: Account?, cursor: String?) = page(host, "type_=Local&sort=New", null, null, cursor)

    override suspend fun feeds(a: Account): List<FeedSource> = Session.withToken(a) { t ->
        fun src(kind: String, param: String, title: String, subtitle: String = "") = FeedSource(a.key, Network.Lemmy, kind, param, title, subtitle)
        buildList {
            add(src("local", "", "Local", "Communities on ${a.host}"))
            add(src("all", "", "All", "Every community ${a.host} knows about"))
            Req("https://${a.host}/api/v3/community/list?type_=Subscribed&limit=50").fetch(t)["communities"].list.forEach {
                val c = it["community"]
                add(src("community", c["id"].str.orEmpty(), c["title"].str ?: c["name"].str.orEmpty(), "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}"))
            }
        }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?): Page {
        val q = when (f.kind) {
            "local" -> "type_=Local&sort=Hot"
            "all" -> "type_=All&sort=Hot"
            else -> "community_id=${f.param}&sort=Hot"
        }
        return Session.withToken(a) { t -> page(a.host, q, t, a.key, cursor) }
    }

    override suspend fun ownId(a: Account) = a.handle.removePrefix("@")

    /** A community's newest posts, by its name@server. */
    suspend fun community(name: String, a: Account?, cursor: String?) = page(a?.host ?: name.substringAfter('@'), "community_name=${enc(name)}&sort=New", a?.token, a?.key, cursor)

    override suspend fun delete(a: Account, p: Post) {
        val id = idOn(a, p).toInt()
        Session.withToken(a) { t ->
            val kind = if (p.isComment) "comment" else "post"
            Req("https://${a.host}/api/v3/$kind/delete").post(jsonBody(buildJsonObject { put("${kind}_id", id); put("deleted", true) })).fetch(t)
        }
    }

    override suspend fun bookmark(a: Account, p: Post, on: Boolean): Post {
        val id = idOn(a, p).toInt()
        return Session.withToken(a) { t ->
            val kind = if (p.isComment) "comment" else "post"
            Req("https://${a.host}/api/v3/$kind/save").method("PUT", jsonBody(buildJsonObject { put("${kind}_id", id); put("save", on) })).fetch(t)
            p.copy(bookmarked = on)
        }
    }

    override suspend fun bookmarks(a: Account): List<Post> = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        Req("$h/api/v3/post/list?saved_only=true&limit=50").fetch(t)["posts"].list.map { lemmyPost(it, a.host, a.key) } +
            Req("$h/api/v3/comment/list?saved_only=true&limit=50").fetch(t)["comments"].list.map { lemmyComment(it, a.host, a.key) }
    }

    override suspend fun thread(p: Post, a: Account?): Thread = moreReplies(p, a, null).let { (down, next) -> Thread(emptyList(), p, down, next) }

    /** Numbered pages of 50, each with its comments' answers to eight levels. */
    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val t = a?.token.takeIf { a?.host == p.host }
        val page = cursor?.toIntOrNull() ?: 1
        val q = if (p.isComment) "parent_id=${p.nativeId}" else "post_id=${p.nativeId}"
        return shapeReplies(p, Req("https://${p.host}/api/v3/comment/list?$q&sort=Top&max_depth=8&type_=All&limit=50&page=$page").fetch(t)["comments"].list, page)
    }

    /** A page of comments as replies to [p], each at its depth below [p] (from the comment's path). */
    internal fun shapeReplies(p: Post, list: List<JsonElement>, page: Int): Pair<List<Pair<Post, Int>>, String?> {
        fun depth(c: JsonElement) = (c["comment"]["path"].str ?: "0.0").count { it == '.' }
        // Depth 1 = answers to [p]: below the comment itself when it's listed, else one above the shallowest listed.
        val base = if (!p.isComment) 0 else list.firstOrNull { it["comment"]["id"].str == p.nativeId }?.let(::depth) ?: ((list.minOfOrNull(::depth) ?: 1) - 1)
        return list.filter { it["comment"]["id"].str != p.nativeId }.map {
            lemmyComment(it, p.host, p.via) to (depth(it) - base).coerceAtLeast(1)
        } to if (list.isEmpty()) null else (page + 1).toString()
    }

    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile {
        val t = a?.token.takeIf { a?.host == ref.host }
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        val r = Req("https://${ref.host}/api/v3/user?${query("username" to ref.id, "limit" to "30", "sort" to "New")}").fetch(t)
        val posts = r["posts"].list.map { lemmyPost(it, ref.host, via) }
        return Profile(lemmyPerson(r["person_view"], ref.host, via), posts, if (posts.isEmpty()) null else "2")
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val t = a?.token.takeIf { a?.host == ref.host }
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        val page = cursor?.toIntOrNull() ?: 1
        val list = Req("https://${ref.host}/api/v3/user?${query("username" to ref.id, "limit" to "30", "sort" to "New", "page" to page.toString())}").fetch(t)["posts"].list
        return Page(list.map { lemmyPost(it, ref.host, via) }, if (list.isEmpty()) null else (page + 1).toString())
    }

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        val page = cursor?.toIntOrNull() ?: 1
        val list = Req("https://$host/api/v3/search?${query("q" to q, "type_" to "Posts", "limit" to "20", "page" to "$page")}").fetch(a?.token)["posts"].list
        return Page(list.map { lemmyPost(it, host, a?.key) }, if (list.isEmpty()) null else (page + 1).toString())
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String): List<Person> =
        Req("https://$host/api/v3/search?${query("q" to q, "type_" to "Users", "limit" to "20")}").fetch(a?.token)["users"].list.map { lemmyPerson(it, host, a?.key) }

    /** Replies and mentions, newest page only: Lemmy pages them by number, not by the oldest one shown. */
    override suspend fun notifications(a: Account, older: Notice?): List<Notice> = if (older != null) emptyList() else Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val replies = Req("$h/api/v3/user/replies?sort=New&limit=20&unread_only=false").fetch(t)["replies"].list
        val mentions = Req("$h/api/v3/user/mention?sort=New&limit=20&unread_only=false").fetch(t)["mentions"].list
        (replies.map { it to NoticeKind.Reply } + mentions.map { it to NoticeKind.Mention }).map { (cv, kind) ->
            val c = lemmyComment(cv, a.host, a.key)
            Notice("${a.key}:${kind.name}:${c.nativeId}", Network.Lemmy, kind, Person(Network.Lemmy, c.authorId, c.author, c.handle, c.avatar, a.host), c.text, c.createdAt, c)
        }
    }

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val uploaded = d.images.map { img -> upload(a, t, img.bytes) }
        if (reply != null) {
            val parent = d.replyTo!!
            // A comment's post id is on the parent's server; find the same post on yours when they differ.
            val postId = if (!parent.isComment) reply else if (parent.host == a.host) parent.threadId
                else Req("$h/api/v3/comment?id=$reply").fetch(t)["comment_view"]["comment"]["post_id"].str
            Req("$h/api/v3/comment/create").post(jsonBody(buildJsonObject {
                put("post_id", (postId ?: error("Couldn't find the post this comment belongs to.")).toInt())
                if (parent.isComment) put("parent_id", reply.toInt())
                put("content", d.text + uploaded.joinToString("") { "\n\n![]($it)" })
            })).fetch(t)
        } else {
            val community = d.community!!.trim().removePrefix("!").removePrefix("c/")
            val id = Req("$h/api/v3/community?${query("name" to community)}").fetch(t)["community_view"]["community"]["id"].int ?: error("Couldn't find $community on ${a.host}.")
            Req("$h/api/v3/post/create").post(jsonBody(buildJsonObject {
                put("name", d.title!!.trim())
                put("community_id", id)
                // The first photo becomes the post's link (Lemmy's image post); the rest go in the body.
                uploaded.firstOrNull()?.let { put("url", it) }
                val body = d.text + uploaded.drop(1).joinToString("") { "\n\n![]($it)" }
                if (body.isNotBlank()) put("body", body)
                d.cw?.takeIf { it.isNotBlank() }?.let { put("nsfw", true) }
            })).fetch(t)
        }
        null
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) {
        val id = idOn(a, p)
        Session.withToken(a) { t ->
            val body = if (p.isComment) buildJsonObject { put("comment_id", id.toInt()); put("content", d.text) }
                else buildJsonObject { put("post_id", id.toInt()); d.title?.takeIf { it.isNotBlank() }?.let { put("name", it) }; put("body", d.text) }
            Req("https://${a.host}/api/v3/${if (p.isComment) "comment" else "post"}").method("PUT", jsonBody(body)).fetch(t)
        }
    }

    /** Uploads to Lemmy's image host (pict-rs) and returns the image URL. */
    private suspend fun upload(a: Account, t: String, bytes: ByteArray): String {
        val r = Req("https://${a.host}/pictrs/image").post(Body.Multipart(emptyList(), listOf(FilePart("images[]", "image.jpg", Upload("image/jpeg", bytes))))).fetch(t)
        val file = r["files"][0]["file"].str ?: error("${a.host} didn't accept the photo.")
        return "https://${a.host}/pictrs/image/$file"
    }

    /** Whether [a] follows community [name] (name@server). */
    suspend fun communityFollowed(a: Account, name: String): Boolean =
        Req("https://${a.host}/api/v3/community?${query("name" to name)}").fetch(a.token)["community_view"]["subscribed"].str.let { it == "Subscribed" || it == "Pending" }

    suspend fun followCommunity(a: Account, name: String, on: Boolean) {
        val id = Req("https://${a.host}/api/v3/community?${query("name" to name)}").fetch(a.token)["community_view"]["community"]["id"].int
            ?: error("${a.host} couldn't find $name.")
        Req("https://${a.host}/api/v3/community/follow").post(jsonBody(buildJsonObject { put("community_id", id); put("follow", on) })).fetch(a.token)
    }

    /** Post lists: numbered pages, starting at 1. */
    suspend fun page(host: String, query: String, token: String?, via: String?, cursor: String?): Page {
        val page = cursor?.toIntOrNull() ?: 1
        val list = Req("https://$host/api/v3/post/list?$query&limit=25&page=$page").fetch(token)["posts"].list
        return Page(list.map { lemmyPost(it, host, via) }, if (list.isEmpty()) null else (page + 1).toString())
    }
}

/** Lemmy moderation: reports on posts and comments, person, community and instance blocks. Lemmy only blocks (no mutes). */
object LemmyModeration : ModerationPart {
    // The server fetches anyone on the fediverse, so it can block them.
    override val blocksAnywhere get() = true
    override val canBlockCommunity get() = true

    override val canMute get() = false
    override val canBlockServer get() = true
    override fun canReport(post: Boolean) = post

    private suspend fun personId(a: Account, t: String, x: Target) =
        Req("https://${a.host}/api/v3/user?${query("username" to x.fullHandle)}").fetch(t)["person_view"]["person"]["id"].int ?: error("${a.host} couldn't find ${x.handle}.")

    private suspend fun send(a: Account, t: String, path: String, body: kotlinx.serialization.json.JsonObject) = Req("https://${a.host}/api/v3/$path").post(jsonBody(body)).fetch(t)

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val p = x.post ?: error("Lemmy takes reports on posts and comments, not people.")
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        val isComment = p.id.startsWith("lemmy-c:")
        val id = LemmyClient.idOn(a, p).toInt()
        Session.withToken(a) { t -> send(a, t, "${if (isComment) "comment" else "post"}/report", buildJsonObject { put(if (isComment) "comment_id" else "post_id", id); put("reason", text) }) }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) {
        Session.withToken(a) { t -> send(a, t, "user/block", buildJsonObject { put("person_id", personId(a, t, x)); put("block", on) }) }
    }

    override suspend fun mute(a: Account, x: Target, on: Boolean) = block(a, x, on)

    override suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        Session.withToken(a) { t ->
            val linked = Req("https://${a.host}/api/v3/federated_instances").fetch(t)["federated_instances"]["linked"].list
            val id = linked.firstOrNull { it["domain"].str == domain }?.get("id").int ?: error("${a.host} doesn't know $domain yet.")
            send(a, t, "site/block", buildJsonObject { put("instance_id", id); put("block", on) })
        }
    }

    /** [name] is community@host. */
    suspend fun blockCommunity(a: Account, name: String, on: Boolean) {
        Session.withToken(a) { t ->
            val id = Req("https://${a.host}/api/v3/community?${query("name" to name.removePrefix("c/"))}").fetch(t)["community_view"]["community"]["id"].int
                ?: error("${a.host} couldn't find $name.")
            send(a, t, "community/block", buildJsonObject { put("community_id", id); put("block", on) })
        }
    }

    override suspend fun synced(a: Account): AccountBlocks = Session.withToken(a) { t ->
        val me = Req("https://${a.host}/api/v3/site").fetch(t)["my_user"]
        val people = me["person_blocks"].list.mapTo(HashSet()) { b ->
            val p = b["target"] ?: b["person"]
            "${p["name"].str}@${cleanHost(p["actor_id"].str.orEmpty())}".lowercase()
        }
        val communities = me["community_blocks"].list.mapTo(HashSet()) { b ->
            val c = b["community"]
            "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}".lowercase()
        }
        val servers = me["instance_blocks"].list.mapNotNullTo(HashSet()) { it["instance"]["domain"].str?.lowercase() }
        // Blocked keywords (newer Lemmy): whole posts with them are hidden there.
        val words = (me["keyword_blocks"].list + me["local_user_view"]["keyword_blocks"].list).mapNotNull { k ->
            (k.str ?: k["keyword"].str)?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it, false)) }
        }
        AccountBlocks(people = people, servers = servers, communities = communities, words = words)
    }

    override suspend fun blocks(a: Account): List<BlockEntry> = Session.withToken(a) { t ->
        val me = Req("https://${a.host}/api/v3/site").fetch(t)["my_user"]
        me["person_blocks"].list.map { b ->
            val p = b["target"] ?: b["person"]
            BlockEntry(BlockKind.Blocked, p["display_name"].str ?: p["name"].str.orEmpty(), "@${p["name"].str}@${cleanHost(p["actor_id"].str.orEmpty())}") {
                send(a, t, "user/block", buildJsonObject { put("person_id", p["id"].int); put("block", false) })
            }
        } + me["community_blocks"].list.map { b ->
            val c = b["community"]
            BlockEntry(BlockKind.Community, c["title"].str ?: c["name"].str.orEmpty(), "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}") {
                send(a, t, "community/block", buildJsonObject { put("community_id", c["id"].int); put("block", false) })
            }
        } + me["instance_blocks"].list.map { b ->
            val i = b["instance"]
            BlockEntry(BlockKind.Server, i["domain"].str.orEmpty(), "") {
                send(a, t, "site/block", buildJsonObject { put("instance_id", i["id"].int); put("block", false) })
            }
        }
    }
}

/** Lemmy's private messages, grouped by the other person. */
object LemmyMessages : MessagesPart {
    private suspend fun me(a: Account, t: String) = Req("https://${a.host}/api/v3/site").fetch(t)["my_user"]["local_user_view"]["person"]["id"].int

    private const val LIMIT = 50

    /** Lemmy pages by number; the cursor is the next page's. */
    private fun next(page: Int, got: Int) = if (got >= LIMIT) (page + 1).toString() else null

    override suspend fun conversations(a: Account, cursor: String?) = Session.withToken(a) { t ->
        val me = me(a, t)
        val page = cursor?.toIntOrNull() ?: 1
        val pms = Req("https://${a.host}/api/v3/private_message/list?unread_only=false&limit=$LIMIT&page=$page").fetch(t)["private_messages"].list
        Chunk(pms.groupBy { pm -> if (pm["creator"]["id"].int == me) pm["recipient"] else pm["creator"] }
            .map { (_, msgs) ->
                val newest = msgs.maxBy { it["private_message"]["published"].str.orEmpty() }
                val other = if (newest["creator"]["id"].int == me) newest["recipient"] else newest["creator"]
                Conversation(a.key, Network.Lemmy, other["id"].str.orEmpty(), listOf(lemmyPerson(buildJsonObject { put("person", other!!) }, a.host, a.key)),
                    newest["private_message"]["content"].str.orEmpty(), time(newest["private_message"]["published"].str),
                    msgs.any { !it["private_message"]["read"].bool && it["creator"]["id"].int != me })
            }
            .sortedByDescending { it.at }, next(page, pms.size))
    }

    override suspend fun messages(a: Account, c: Conversation, cursor: String?) = Session.withToken(a) { t ->
        val me = me(a, t)
        val page = cursor?.toIntOrNull() ?: 1
        val pms = Req("https://${a.host}/api/v3/private_message/list?unread_only=false&limit=$LIMIT&page=$page&creator_id=${c.ref}").fetch(t)["private_messages"].list
        Chunk(pms.filter { it["creator"]["id"].str == c.ref || it["recipient"]["id"].str == c.ref }
            .map { pm -> Message(pm["private_message"]["id"].str.orEmpty(), pm["creator"]["id"].int == me, pm["private_message"]["content"].str.orEmpty(), time(pm["private_message"]["published"].str)) }
            .sortedBy { it.at }, next(page, pms.size))
    }

    override suspend fun send(a: Account, c: Conversation, text: String) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v3/private_message").post(jsonBody(buildJsonObject { put("content", text); put("recipient_id", c.ref.toInt()) })).fetch(t) }
    }

    override suspend fun start(a: Account, person: Person): Conversation {
        val ref = Session.withToken(a) { t -> Req("https://${a.host}/api/v3/user?${query("username" to person.handle.removePrefix("@"))}").fetch(t)["person_view"]["person"]["id"].str }
            ?: error("Can't message ${person.handle} from ${a.host}.")
        return Conversation(a.key, Network.Lemmy, ref, listOf(person), "", kotlin.time.Clock.System.now(), false)
    }
}

/** Lemmy accounts join Lemmy communities. */
object LemmyGroups : GroupsPart {
    override suspend fun joined(a: Account, s: Showcase) = Session.withToken(a) { t ->
        when (Req("https://${a.host}/api/v3/community?${query("name" to Groups.lemmyName(s))}").fetch(t)["community_view"]["subscribed"].str) {
            "Subscribed" -> Groups.Joined.Yes
            "Pending" -> Groups.Joined.Requested
            else -> Groups.Joined.No
        }
    }

    override suspend fun join(a: Account, s: Showcase, on: Boolean): Groups.Joined {
        LemmyClient.followCommunity(a, Groups.lemmyName(s), on)
        return if (on) Groups.Joined.Yes else Groups.Joined.No
    }
}

/** Your Lemmy profile (display name, bio, pictures). Lemmy has no follow requests. */
object LemmyAccount : AccountPart {
    private suspend fun save(a: Account, t: String, body: kotlinx.serialization.json.JsonObject) =
        Req("https://${a.host}/api/v3/user/save_user_settings").method("PUT", jsonBody(body)).fetch(t)

    override suspend fun updateProfile(a: Account, name: String, bio: String) {
        Session.withToken(a) { t -> save(a, t, buildJsonObject { put("display_name", name); put("bio", bio) }) }
    }

    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        if (avatar == null && banner == null) return
        Session.withToken(a) { t ->
            suspend fun upload(b: ByteArray) = "https://${a.host}/pictrs/image/" +
                Req("https://${a.host}/pictrs/image").post(Body.Multipart(emptyList(), listOf(FilePart("images[]", "image.jpg", Upload("image/jpeg", b))))).fetch(t)["files"][0]["file"].str
            val av = avatar?.let { upload(it) }
            val bn = banner?.let { upload(it) }
            save(a, t, buildJsonObject { av?.let { put("avatar", it) }; bn?.let { put("banner", it) } })
        }
    }
}

/** Lemmy signs in with a password (and a two-factor code when the account has one). */
object LemmySignIn : SignInPart {
    override suspend fun signIn(host: String, user: String, password: String, code: String?): Account {
        val r = try {
            Req("https://$host/api/v3/user/login").post(jsonBody(buildJsonObject {
                put("username_or_email", user.trim()); put("password", password)
                code?.takeIf { it.isNotBlank() }?.let { put("totp_2fa_token", it.trim()) }
            })).fetch()
        } catch (e: HttpError) {
            if ("missing_totp_token" in e.body) throw Sources.NeedsCode()
            throw e
        }
        val jwt = r["jwt"].str ?: error(if (r["verify_email_sent"].bool) "Confirm your email first." else "$host didn't sign you in.")
        return Account(Network.Lemmy, host, "@${user.trim().substringBefore('@')}@$host", jwt)
    }
}

/** Lemmy's servers from lemmyverse.net; sign-up runs inside MaruMaru (with the server's captcha and question). */
object LemmyDirectory : DirectoryPart {
    override val software = setOf("lemmy")

    override fun defaultServer(lang: String) = mapOf("de" to "feddit.org", "fr" to "jlai.lu")[lang] ?: "lemmy.world"

    override suspend fun servers(): List<ServerInfo> = Req("https://data.lemmyverse.net/data/instance.full.json").fetch().list
        .filterNot { it["isSuspicious"].bool }
        .sortedByDescending { it["score"].float ?: 0f }
        .take(150)
        .map {
            // reg_mode follows Lemmy's RegistrationMode enum: 0 Closed, 1 RequireApplication, 2 Open.
            val mode = it["reg_mode"].int
            ServerInfo(Network.Lemmy, it["baseurl"].str.orEmpty(), it["name"].str ?: it["baseurl"].str.orEmpty(), it["desc"].str.orEmpty(), it["usage"]["users"]["total"].int,
                mode != 0, mode == 1, it["banner"].str ?: it["icon"].str, it["langs"].list.mapNotNull { l -> l.str }.filter { l -> l != "all" && l != "und" })
        }

    override suspend fun details(host: String): ServerDetails {
        val s = Req("https://$host/api/v3/site").fetch()
        val site = s["site_view"]["site"]
        val local = s["site_view"]["local_site"]
        val mode = local["registration_mode"].str
        return ServerDetails(
            ServerInfo(Network.Lemmy, host, site["name"].str ?: host, site["description"].str.orEmpty(), s["site_view"]["counts"]["users"].int,
                mode != "Closed", mode == "RequireApplication", site["banner"].str ?: site["icon"].str),
            about = site["sidebar"].str ?: site["description"].str.orEmpty(), aboutFormat = TextFormat.Markdown,
            rules = emptyList(),
            admin = s["admins"].list.firstOrNull()?.let { "@${it["person"]["name"].str}@$host" },
            contact = null, version = s["version"].str,
            question = local["application_question"].str?.takeIf { mode == "RequireApplication" },
            captcha = local["captcha_enabled"].bool,
            emailRequired = local["require_email_verification"].bool,
        )
    }

    override fun signUpPage(host: String) = "https://$host/signup"
    override val nativeSignUp get() = true

    suspend fun captcha(host: String): Captcha? = Req("https://$host/api/v3/user/get_captcha").fetch()["ok"]?.let {
        Captcha(it["uuid"].str.orEmpty(), @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) kotlin.io.encoding.Base64.Default.decode(it["png"].str.orEmpty()))
    }

    suspend fun signUp(host: String, user: String, password: String, email: String, answer: String, captcha: Captcha?, captchaAnswer: String): SignUpResult {
        val r = Req("https://$host/api/v3/user/register").post(jsonBody(buildJsonObject {
            put("username", user.trim()); put("password", password); put("password_verify", password); put("show_nsfw", false)
            if (email.isNotBlank()) put("email", email.trim())
            if (answer.isNotBlank()) put("answer", answer.trim())
            captcha?.let { put("captcha_uuid", it.uuid); put("captcha_answer", captchaAnswer.trim()) }
        })).fetch()
        r["jwt"].str?.let { return SignUpResult.SignedIn(Account(Network.Lemmy, host, "@${user.trim()}@$host", it)) }
        return SignUpResult.Pending(
            when {
                r["registration_created"].bool -> "$host will review your application. Sign in once it's approved."
                r["verify_email_sent"].bool -> "Check your email to confirm the account, then sign in."
                else -> "Account created. Sign in to MaruMaru."
            },
        )
    }
}

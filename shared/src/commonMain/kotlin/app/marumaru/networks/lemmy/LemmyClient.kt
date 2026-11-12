package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Lemmy: communities of link and text posts, with threaded comments and votes. */
object LemmyClient : NetworkClient, Timeline {
    override val timeline get() = this

    private val Post.isComment get() = id.startsWith("lemmy-c:")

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

package app.marumaru

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The Mastodon API, spoken by Mastodon, Pixelfed and Friendica (and GoToSocial, Akkoma and others behind them). */
class MastodonApi(private val n: Network) : NetworkClient, Timeline {
    override val timeline get() = this

    /** Signed out, Pixelfed refuses /api/v1 but answers the same thing under /api/pixelfed/v1. */
    private fun v1(token: String?) = if (n == Network.Pixelfed && token == null) "pixelfed/v1" else "v1"

    override suspend fun resolvePost(a: Account, p: Post): String {
        val url = p.url ?: error("This post has no link to look up on ${a.host}.")
        return Req("https://${a.host}/api/v2/search?${query("q" to url, "resolve" to "true", "type" to "statuses", "limit" to "1")}").fetch(a.token)["statuses"][0]["id"].str
            ?: error("${a.host} couldn't find this post.")
    }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/statuses/${idOn(a, p)}/${if (on) "favourite" else "unfavourite"}").post(Body.Form(emptyList())).fetch(t)
        p.copy(liked = on)
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/statuses/${idOn(a, p)}/${if (on) "reblog" else "unreblog"}").post(Body.Form(emptyList())).fetch(t)
        p.copy(reposted = on)
    }

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val id = if (person.host == a.host) person.id else Req("$h/api/v2/search?${query("q" to person.handle, "resolve" to "true", "type" to "accounts", "limit" to "1")}").fetch(t)["accounts"][0]["id"].str
            ?: error("${a.host} couldn't find ${person.handle}.")
        Req("$h/api/v1/accounts/$id/${if (on) "follow" else "unfollow"}").post(Body.Form(emptyList())).fetch(t)
        person.copy(isFollowing = on)
    }

    override suspend fun thread(p: Post, a: Account?): Thread =
        shapeThread(p, Req("https://${p.host}/api/v1/statuses/${p.nativeId}/context").fetch(a?.token.takeIf { a?.host == p.host }))

    /** [p]'s thread from its context: each reply one level below the post it answers. */
    internal fun shapeThread(p: Post, ctx: kotlinx.serialization.json.JsonElement): Thread {
        val depth = mutableMapOf(p.nativeId to 0)
        val replies = ctx["descendants"].list.map { s ->
            val d = (depth[s["in_reply_to_id"].str] ?: 0) + 1
            depth[s["id"].str.orEmpty()] = d
            mastodonPost(n, p.host, s, p.via) to d
        }
        return Thread(ctx["ancestors"].list.map { mastodonPost(n, p.host, it, p.via) }, p, replies)
    }

    /** The context call returns every reply at once. */
    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?) = emptyList<Pair<Post, Int>>() to null

    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile {
        val t = a?.token.takeIf { a?.host == ref.host }
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        val h = "https://${ref.host}"
        // Its own scope, so a failed request ends just this attempt and the handle lookup below can still run.
        suspend fun load(id: String): Profile = coroutineScope {
            val person = async(Dispatchers.IO) { mastodonPerson(n, ref.host, Req("$h/api/${v1(t)}/accounts/$id").fetch(t), via) }
            val following = async(Dispatchers.IO) { runCatching { t?.let { Req("$h/api/v1/accounts/relationships?${query("id[]" to id)}").fetch(it)[0]["following"].bool } }.getOrNull() }
            val posts = async(Dispatchers.IO) { if (!withPosts) Page(emptyList(), null) else profilePosts(ref.copy(id = id), a, null) }
            Profile(person.await().copy(isFollowing = following.await()), posts.await().posts, posts.await().next)
        }
        return try {
            load(ref.id)
        } catch (e: HttpError) {
            // An id from another server (a post relayed by FediBuzz): find them here by their handle instead.
            val acct = ref.handle?.removePrefix("@")?.removeSuffix("@${ref.host}")
            if (e.code != 404 || acct == null) throw e
            load(Req("$h/api/v1/accounts/lookup?${query("acct" to acct)}").fetch(t)["id"].str ?: throw e)
        }
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val t = a?.token.takeIf { a?.host == ref.host }
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        return page(ref.host, "/api/${v1(t)}/accounts/${ref.id}/statuses?limit=30&exclude_replies=true", t, via, cursor)
    }

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        // Pixelfed won't search for signed-out apps; the words as a tag is the nearest it answers.
        if (n == Network.Pixelfed && a == null) return pixelfedTag(host, q.filter { it.isLetterOrDigit() }, cursor)
        val offset = cursor?.toIntOrNull() ?: 0
        val list = Req("https://$host/api/v2/search?${query("q" to q, "type" to "statuses", "limit" to "20", "offset" to "$offset", "resolve" to (a != null && offset == 0).toString())}").fetch(a?.token)["statuses"].list
        return Page(list.map { mastodonPost(n, host, it, a?.key) }, if (list.isEmpty()) null else (offset + list.size).toString())
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String): List<Person> =
        Req("https://$host/api/v2/search?${query("q" to q, "type" to "accounts", "limit" to "20", "resolve" to (a != null).toString())}").fetch(a?.token)["accounts"].list
            .map { mastodonPerson(n, host, it, a?.key) }

    override suspend fun notifications(a: Account, older: Notice?): List<Notice> = Session.withToken(a) { t ->
        val oldId = older?.id?.removePrefix(a.key + ":")
        Req("https://${a.host}/api/v1/notifications?limit=30" + (oldId?.let { "&max_id=${enc(it)}" } ?: "")).fetch(t).list.map { item ->
            val status = item["status"]?.let { mastodonPost(n, a.host, it, a.key) }
            val kind = when (item["type"].str) {
                "mention" -> if (status?.isReply == true) NoticeKind.Reply else NoticeKind.Mention
                "reblog" -> NoticeKind.Repost
                "favourite" -> NoticeKind.Reaction
                "follow", "follow_request" -> NoticeKind.Follow
                else -> NoticeKind.Other
            }
            Notice("${a.key}:${item["id"].str}", n, kind, item["account"]?.let { mastodonPerson(n, a.host, it, a.key) }, status?.text.orEmpty(), time(item["created_at"].str), status)
        }
    }

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val mediaPath = if (n == Network.Pixelfed) "/api/v1/media" else "/api/v2/media"
        val ids = d.images.map { img ->
            Req(h + mediaPath).post(Body.Multipart(listOf("description" to img.alt), listOf(FilePart("file", "image.jpg", Upload("image/jpeg", img.bytes))))).fetch(t)["id"].str!!
        }
        val options = d.poll?.options?.filter { it.isNotBlank() }.orEmpty()
        val fields = buildList {
            add("status" to d.text)
            add("visibility" to "public")
            d.lang?.let { add("language" to it) }
            d.cw?.takeIf { it.isNotBlank() }?.let { add("spoiler_text" to it); add("sensitive" to "true") }
            reply?.let { add("in_reply_to_id" to it) }
            d.quote?.let { add("quoted_status_id" to idOn(a, it)) } // Mastodon 4.5+
            ids.forEach { add("media_ids[]" to it) }
            if (options.isNotEmpty()) {
                options.forEach { add("poll[options][]" to it) }
                add("poll[expires_in]" to (d.poll!!.hours * 3600).toString())
                add("poll[multiple]" to d.poll.multiple.toString())
            }
        }
        Social.posted(a, Req("$h/api/v1/statuses").post(Body.Form(fields)).fetch(t)["id"].str, d)
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) {
        if (n != Network.Mastodon) error("${networkName(n, a.host)} posts can't be edited from here")
        Session.withToken(a) { t ->
            Req("https://${a.host}/api/v1/statuses/${idOn(a, p)}").method("PUT", Body.Form(listOfNotNull("status" to d.text, "spoiler_text" to d.cw.orEmpty(), d.lang?.let { "language" to it }))).fetch(t)
        }
    }

    /** Timelines: older pages via max_id = the last status id. */
    suspend fun page(host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val list = Req(Paged.join("https://$host$path", cursor?.let { "max_id=${enc(it)}" })).fetch(token).list
        return Page(list.map { mastodonPost(n, host, it, via) }, list.lastOrNull()?.get("id").str)
    }

    /** Trends page by offset instead. */
    suspend fun offsetPage(host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val offset = cursor?.toIntOrNull() ?: 0
        val list = Req(Paged.join("https://$host$path", "offset=$offset")).fetch(token).list
        return Page(list.map { mastodonPost(n, host, it, via) }, if (list.isEmpty()) null else (offset + list.size).toString())
    }

    // What Pixelfed shows people who aren't signed in: its own API refuses them, its discover pages don't.

    suspend fun pixelfedTag(host: String, tag: String, cursor: String?): Page {
        val page = cursor?.toIntOrNull() ?: 1
        val list = Req("https://$host/api/pixelfed/v2/discover/tag?${query("hashtag" to tag, "page" to "$page")}").fetch()["tags"].list.mapNotNull { it["status"] }
        return Page(list.map { mastodonPost(Network.Pixelfed, host, it, null) }, if (list.isEmpty()) null else (page + 1).toString())
    }

    /** The server's popular posts today: the closest a signed-out app gets to its timeline. */
    suspend fun pixelfedTrending(host: String): Page =
        Page(Req("https://$host/api/pixelfed/v2/discover/posts/trending?range=daily").fetch().list.map { mastodonPost(Network.Pixelfed, host, it, null) }, null)
}

/** The Mastodon-API client for [n] (Mastodon, Pixelfed or Friendica). */
fun mastodonApi(n: Network) = n.client as MastodonApi

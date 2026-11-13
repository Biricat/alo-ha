package app.marumaru

import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.websocket.readText

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The Mastodon API, spoken by Mastodon, Pixelfed and Friendica (and GoToSocial, Akkoma and others behind them). */
class MastodonApi(private val n: Network) : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this

    private val caps = when (n) {
        Network.Pixelfed -> Capabilities(charLimit = 500, bookmarks = true, followRequests = true, connections = true, tags = true, search = true, needsPhoto = true)
        Network.Friendica -> Capabilities(bookmarks = true, followRequests = true, connections = true, tags = true, search = true)
        else -> Capabilities(charLimit = 500, nativeQuotes = true, polls = true, edits = true, bookmarks = true, threads = true, followRequests = true, connections = true, tags = true, search = true)
    }
    override fun capabilities(a: Account?) = caps
    override val federation get() = Federation.ActivityPub
    override val reachRank get() = when (n) { Network.Mastodon -> 0; Network.Friendica -> 1; else -> 3 }
    override val trendsPerServer get() = true
    override val moderation = MastodonModeration(n)

    // Pixelfed has no lists.
    override val lists = if (n == Network.Pixelfed) null else MastodonLists(n)
    override val messages = MastodonMessages(n)
    /** Mastodon's push API; Pixelfed only where a server answers it (otherwise the timed check stays). */
    override val push = MastodonPush
    override val stream = MastodonStream
    override val groups = MastodonGroups(n)
    override val account = MastodonAccount(n)
    override val signIn = MastodonSignIn(n)
    override val directory = MastodonDirectory(n)

    // Friendica's groups are its showcases; Mastodon and Pixelfed have none to list.
    override val showcaseTitle get() = if (n == Network.Friendica) "Groups" else "Feeds"

    override fun page(b: DiscoverBuilder): () -> DiscoverPage = if (n == Network.Pixelfed) pixelfedPage(b) else mastodonPage(b)

    private fun mastodonPage(b: DiscoverBuilder): () -> DiscoverPage {
        val a = b.account
        val h = a?.host ?: Browse.host(n)
        val groups = b.soon(emptyList()) { if (n == Network.Friendica) FriendicaGroups.listed() else emptyList() }
        val tags = b.tags()
        val links = SafeList<NewsLink>()
        val posts = b.posts()
        // The directory of everyone your server knows, not only its own members.
        val people = b.soon(emptyList()) { Req("https://$h/api/v1/directory?local=false&order=active&limit=20").fetch(a?.token).list.map { mastodonPerson(n, h, it, a?.key) } }
        // Trends from server after server, merged: what the whole fediverse is talking about. More Popular posts come
        // from the federated timeline of your server (or the browse server).
        val page = {
            DiscoverPage(
                Discover.topTags(tags, n, "people today"), people.get(), groups.get(),
                links = links.filter { it.url.isNotBlank() }.distinctBy { it.url.substringBefore('?') }.take(12),
                posts = Discover.mergeTrending(posts.toList()).take(Discover.MAX_POSTS), next = TIMELINE,
            )
        }
        b.waves { s ->
            val t = a?.token.takeIf { a?.host == s }
            runCatching { posts += Req("https://$s/api/v1/trends/statuses?limit=20").fetch(t).list.map { mastodonPost(n, s, it, a?.key.takeIf { _ -> a?.host == s }) } }
            runCatching { Discover.countTags(tags, Req("https://$s/api/v1/trends/tags?limit=20").fetch(t).list, "name") { it["history"][0]["accounts"].str?.toIntOrNull() ?: 0 } }
            runCatching {
                Req("https://$s/api/v1/trends/links?limit=8").fetch(t).list.forEach { l ->
                    links += NewsLink(l["url"].str.orEmpty(), l["title"].str.orEmpty(), l["provider_name"].str?.ifBlank { null } ?: cleanHost(l["url"].str.orEmpty()), l["image"].str)
                }
            }
        }
        return page
    }

    private fun pixelfedPage(b: DiscoverBuilder): () -> DiscoverPage {
        val posts = b.posts()
        b.waves { s -> runCatching { posts += Discover.trendingOn(n, s, b.account) } }
        return {
            val top = Discover.mergeTrending(posts.toList()).take(Discover.MAX_POSTS)
            // Pixelfed has no public people directory; the authors of today's trending photos stand in.
            DiscoverPage(people = top.distinctBy { it.handle }.take(15).map { Person(n, it.authorId, it.author, it.handle, it.avatar, it.host, via = it.via) }, posts = top, next = TIMELINE)
        }
    }

    override suspend fun trending(host: String, a: Account?): List<Post> =
        Req(if (n == Network.Pixelfed) "https://$host/api/pixelfed/v2/discover/posts/trending?range=daily" else "https://$host/api/v1/trends/statuses?limit=20")
            .fetch(a?.token).list.map { mastodonPost(n, host, it, a?.key) }

    override suspend fun searchShowcases(host: String, a: Account?, q: String): List<Showcase> = if (n == Network.Friendica) FriendicaGroups.search(q) else emptyList()

    /** Page size: Pixelfed refuses more than 24. */
    private val max = if (n == Network.Pixelfed) 24 else 30

    /** Signed out, Pixelfed refuses /api/v1 but answers the same thing under /api/pixelfed/v1. */
    private fun v1(token: String?) = if (n == Network.Pixelfed && token == null) "pixelfed/v1" else "v1"

    override suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef {
        val h = handle.removePrefix("@")
        val acct = if (h.substringAfter('@', "") == host) h.substringBefore('@') else h
        val id = Req("https://$host/api/v1/accounts/lookup?${query("acct" to acct)}").fetch()["id"].str ?: error("$host couldn't find @$h.")
        return ProfileRef(n, host, id, via)
    }

    override suspend fun resolvePerson(a: Account, handle: String): ProfileRef {
        val h = handle.removePrefix("@")
        val id = Session.withToken(a) { t -> Req("https://${a.host}/api/v2/search?${query("q" to "@$h", "resolve" to "true", "type" to "accounts", "limit" to "1")}").fetch(t)["accounts"][0]["id"].str }
            ?: error("${a.host} couldn't find @$h. It may block ${h.substringAfter('@')}.")
        return ProfileRef(n, a.host, id, a.key)
    }

    // Mastodon links look like host/@user/123; Pixelfed's like host/p/user/123.
    private val postLink = if (n == Network.Pixelfed) Regex("""^https://([^/]+)/p/[^/]+/(\d+)/?$""") else Regex("""^https://([^/]+)/@[^/]+/(\d+)/?$""")

    override fun isPostLink(url: String) = n != Network.Friendica && postLink.containsMatchIn(url)

    override suspend fun postFromLink(url: String): Post? {
        if (n == Network.Friendica) return null
        val m = postLink.find(url) ?: return null
        return mastodonPost(n, m.groupValues[1], Req("https://${m.groupValues[1]}/api/v1/statuses/${m.groupValues[2]}").fetch(), null)
    }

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

    override suspend fun home(a: Account, cursor: String?) = Session.withToken(a) { t -> page(a.host, "/api/v1/timelines/home?limit=$max", t, a.key, cursor) }

    override suspend fun popular(host: String, a: Account?, cursor: String?): Page {
        val t = a?.token
        if (n == Network.Pixelfed) {
            return if (cursor == null) Page(Req("https://$host/api/pixelfed/v2/discover/posts/trending?range=daily").fetch(t).list.map { mastodonPost(n, host, it, a?.key) }, TIMELINE)
            else continuing { page(host, "/api/v1/timelines/public?remote=true&limit=$max", t, a?.key, cursor.removePrefix(TIMELINE).ifEmpty { null }) }
        }
        // Trending lists are short (a few dozen posts). When one runs out, the feed carries on with everything the
        // server sees from across the fediverse (its federated timeline): the cursor switches to "tl:<timeline cursor>".
        if (cursor?.startsWith(TIMELINE) == true) return continuing { page(host, "/api/v1/timelines/public?limit=$max", t, a?.key, cursor.removePrefix(TIMELINE).ifEmpty { null }) }
        val trends = offsetPage(host, "/api/v1/trends/statuses?limit=$max", t, a?.key, cursor)
        return if (trends.posts.isEmpty()) continuing(first = cursor == null) { page(host, "/api/v1/timelines/public?limit=$max", t, a?.key, null) } else trends
    }

    override suspend fun local(host: String, a: Account?, cursor: String?): Page =
        // Signed out, Pixelfed shows only its trending posts.
        if (n == Network.Pixelfed && a == null) { if (cursor == null) pixelfedTrending(host) else Page(emptyList(), null) }
        else page(host, "/api/v1/timelines/public?local=true&limit=$max", a?.token.takeIf { n == Network.Pixelfed }, a?.key.takeIf { n == Network.Pixelfed }, cursor)

    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?): Page = when {
        // Friendica shows tags only to people signed in there.
        n == Network.Friendica && a == null -> error("Sign in to see #$tag on Friendica servers.")
        // Signed out, Pixelfed only answers tags through its discover page (numbered pages).
        n == Network.Pixelfed && a == null -> pixelfedTag(host, tag, cursor)
        else -> page(host, "/api/v1/timelines/tag/${enc(tag)}?limit=$max", a?.token, a?.key, cursor)
    }

    override suspend fun feeds(a: Account): List<FeedSource> = Session.withToken(a) { t ->
        fun src(kind: String, param: String, title: String, subtitle: String = "") = FeedSource(a.key, n, kind, param, title, subtitle)
        buildList {
            add(src("local", "", "Local", "Everyone on ${a.host}"))
            add(src("federated", "", "Federated", "Everyone ${a.host} knows about"))
            if (n != Network.Pixelfed) {
                Req("https://${a.host}/api/v1/lists").fetch(t).list.forEach { add(src("list", it["id"].str.orEmpty(), it["title"].str.orEmpty(), "Your list")) }
                Req("https://${a.host}/api/v1/followed_tags?limit=40").fetch(t).list.forEach { add(src("tag", it["name"].str.orEmpty(), "#${it["name"].str}", "Followed tag")) }
            }
        }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?): Page {
        val path = when (f.kind) {
            "local" -> "timelines/public?local=true&limit=$max"
            "federated" -> "timelines/public?limit=$max"
            "list" -> "timelines/list/${f.param}?limit=$max"
            else -> "timelines/tag/${enc(f.param)}?limit=$max"
        }
        return Session.withToken(a) { t -> page(a.host, "/api/v1/$path", t, a.key, cursor) }
    }

    /** Older sign-ins didn't store the account id, so it's looked up. */
    override suspend fun ownId(a: Account) = a.extra ?: Req("https://${a.host}/api/v1/accounts/verify_credentials").fetch(a.token)["id"].str.orEmpty()

    override suspend fun delete(a: Account, p: Post) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/statuses/${idOn(a, p)}").delete().fetch(t) }
    }

    override suspend fun bookmark(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/statuses/${idOn(a, p)}/${if (on) "bookmark" else "unbookmark"}").post(Body.Form(emptyList())).fetch(t)
        p.copy(bookmarked = on)
    }

    override suspend fun bookmarks(a: Account): List<Post> = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/bookmarks?limit=$max").fetch(t).list.map { mastodonPost(n, a.host, it, a.key) }
    }

    override suspend fun votePoll(a: Account, p: Post, choices: Set<Int>): Post = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val poll = p.poll ?: error("No poll here.")
        // The poll id differs per server, so look the post up on yours first.
        val pollId = if (p.host == a.host) poll.id else Req("$h/api/v1/statuses/${idOn(a, p)}").fetch(t)["poll"]["id"].str ?: error("No poll here.")
        val r = Req("$h/api/v1/polls/$pollId/votes").post(jsonBody(kotlinx.serialization.json.buildJsonObject {
            put("choices", kotlinx.serialization.json.JsonArray(choices.map { kotlinx.serialization.json.JsonPrimitive(it.toString()) }))
        })).fetch(t)
        p.copy(poll = poll.copy(voted = choices, options = r["options"].list.map { PollOption(it["title"].str.orEmpty(), it["votes_count"].int) }.ifEmpty { poll.options }))
    }

    override suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> {
        val same = a != null && a.host == ref.host && a.network == ref.network
        val url = cursor ?: "https://${ref.host}/api/v1/accounts/${ref.id}/${if (following) "following" else "followers"}?limit=${if (n == Network.Pixelfed) 24 else 80}"
        val (list, next) = Req(url).fetchPage(a?.token.takeIf { same })
        return list.list.map { mastodonPerson(n, ref.host, it, a?.key.takeIf { same }) } to next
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
        return page(ref.host, "/api/${v1(t)}/accounts/${ref.id}/statuses?limit=$max&exclude_replies=true", t, via, cursor)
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
        Req("https://${a.host}/api/v1/notifications?limit=$max" + (oldId?.let { "&max_id=${enc(it)}" } ?: "")).fetch(t).list.map { item ->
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

/** Mastodon-API moderation: reports, blocks, mutes, filters for muted words, and domain blocks. */
class MastodonModeration(private val n: Network) : ModerationPart {
    // The server fetches anyone on the fediverse, so it can block them.
    override val blocksAnywhere get() = true

    override val canBlockServer get() = true
    override val canMuteWords get() = true

    /** [x]'s account id on [a]'s server. */
    private suspend fun id(a: Account, t: String, x: Target) = if (x.host == a.host) x.authorId else
        Req("https://${a.host}/api/v2/search?${query("q" to "@" + x.fullHandle, "resolve" to "true", "type" to "accounts", "limit" to "1")}").fetch(t)["accounts"][0]["id"].str
            ?: error("${a.host} couldn't find ${x.handle}.")

    private suspend fun form(a: Account, t: String, path: String, vararg fields: Pair<String, String>) =
        Req("https://${a.host}$path").post(Body.Form(fields.toList())).fetch(t)

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        val post = x.post?.let { mastodonApi(n).idOn(a, it) }
        Session.withToken(a) { t ->
            form(a, t, "/api/v1/reports", *listOfNotNull(
                "account_id" to id(a, t, x),
                post?.let { "status_ids[]" to it },
                "comment" to text,
                "category" to reason.mastodon,
                "forward" to forward.toString(), // also tells the other server's moderators
            ).toTypedArray())
        }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) { Session.withToken(a) { t -> form(a, t, "/api/v1/accounts/${id(a, t, x)}/${if (on) "block" else "unblock"}") } }

    override suspend fun mute(a: Account, x: Target, on: Boolean) { Session.withToken(a) { t -> form(a, t, "/api/v1/accounts/${id(a, t, x)}/${if (on) "mute" else "unmute"}") } }

    /** A filter of its own per word, hiding it everywhere; v1 filters on servers without v2 (Pixelfed, Friendica). */
    override suspend fun muteWord(a: Account, word: String, on: Boolean) = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val contexts = listOf("home", "notifications", "public", "thread", "account").map { "context[]" to it }
        val v2 = runCatching { Req("$h/api/v2/filters").fetch(t).list }
        if (v2.isSuccess) {
            val mine = v2.getOrThrow().filter { f -> f["keywords"].list.any { it["keyword"].str.equals(word, ignoreCase = true) } }
            if (on) { if (mine.isEmpty()) form(a, t, "/api/v2/filters", "title" to word, *contexts.toTypedArray(), "filter_action" to "hide",
                "keywords_attributes[][keyword]" to word, "keywords_attributes[][whole_word]" to "false") }
            else mine.forEach { f -> Req("$h/api/v2/filters/${f["id"].str}").delete().fetch(t) }
        } else {
            val mine = Req("$h/api/v1/filters").fetch(t).list.filter { it["phrase"].str.equals(word, ignoreCase = true) }
            if (on) { if (mine.isEmpty()) form(a, t, "/api/v1/filters", "phrase" to word, *contexts.toTypedArray(), "irreversible" to "true", "whole_word" to "false") }
            else mine.forEach { f -> Req("$h/api/v1/filters/${f["id"].str}").delete().fetch(t) }
        }
    }

    override suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/domain_blocks").method(if (on) "POST" else "DELETE", Body.Form(listOf("domain" to domain))).fetch(t) }
    }

    override suspend fun synced(a: Account): AccountBlocks = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        suspend fun pages(first: String): List<kotlinx.serialization.json.JsonElement> {
            val out = mutableListOf<kotlinx.serialization.json.JsonElement>()
            var url: String? = first
            repeat(AccountSync.PAGES) {
                val (page, next) = Req(url ?: return out).fetchPage(t)
                out += page.list
                url = next
            }
            return out
        }
        fun expired(at: String?) = at != null && runCatching { kotlin.time.Instant.parse(at) < kotlin.time.Clock.System.now() }.getOrDefault(false)
        val people = (pages("$h/api/v1/blocks?limit=${if (n == Network.Pixelfed) 24 else 80}") + pages("$h/api/v1/mutes?limit=${if (n == Network.Pixelfed) 24 else 80}")).mapTo(HashSet()) { AccountSync.address(it["acct"].str, a.host) }
        val servers = runCatching { pages("$h/api/v1/domain_blocks?limit=${if (n == Network.Pixelfed) 24 else 200}").mapNotNullTo(HashSet()) { it.str?.lowercase() } }.getOrDefault(emptySet())
        // Keyword filters: v2 on Mastodon 4+, v1 elsewhere (Pixelfed, Friendica, older servers). Warn-only ones too,
        // since a filtered post here would otherwise show with no warning at all.
        val words = runCatching {
            Req("$h/api/v2/filters").fetch(t).list.filter { !expired(it["expires_at"].str) }.flatMap { f ->
                f["keywords"].list.mapNotNull { k -> k["keyword"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it, k["whole_word"].bool)) } }
            }
        }.getOrElse {
            runCatching {
                Req("$h/api/v1/filters").fetch(t).list.filter { !expired(it["expires_at"].str) }.mapNotNull { f ->
                    f["phrase"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it, f["whole_word"].bool)) }
                }
            }.getOrDefault(emptyList())
        }
        AccountBlocks(people = people, servers = servers, words = words)
    }

    override suspend fun blocks(a: Account): List<BlockEntry> = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        suspend fun people(path: String, kind: BlockKind, undo: String) = Req("$h/api/v1/$path?limit=${if (n == Network.Pixelfed) 24 else 80}").fetch(t).list.map { p ->
            BlockEntry(kind, p["display_name"].str?.ifBlank { null } ?: p["username"].str.orEmpty(), "@" + p["acct"].str) {
                form(a, t, "/api/v1/accounts/${p["id"].str}/$undo")
            }
        }
        people("blocks", BlockKind.Blocked, "unblock") + people("mutes", BlockKind.Muted, "unmute") +
            Req("$h/api/v1/domain_blocks?limit=${if (n == Network.Pixelfed) 24 else 200}").fetch(t).list.mapNotNull { it.str }.map { d -> BlockEntry(BlockKind.Server, d, "") { blockServer(a, d, false) } }
    }
}

/** Mastodon and Friendica lists. */
class MastodonLists(private val n: Network) : ListsPart {
    override suspend fun lists(a: Account) = Session.withToken(a) { t -> Req("https://${a.host}/api/v1/lists").fetch(t).list.map { UserList(it["id"].str.orEmpty(), it["title"].str.orEmpty()) } }

    override suspend fun create(a: Account, title: String) { Session.withToken(a) { t -> Req("https://${a.host}/api/v1/lists").post(Body.Form(listOf("title" to title))).fetch(t) } }

    override suspend fun delete(a: Account, l: UserList) { Session.withToken(a) { t -> Req("https://${a.host}/api/v1/lists/${l.id}").delete().fetch(t) } }

    override suspend fun members(a: Account, l: UserList) = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/lists/${l.id}/accounts?limit=0").fetch(t).list.map { mastodonPerson(n, a.host, it, a.key).let { p -> p to p.id } }
    }

    override suspend fun add(a: Account, l: UserList, person: Person) {
        Session.withToken(a) { t ->
            val h = "https://${a.host}"
            val id = if (person.host == a.host) person.id else
                Req("$h/api/v2/search?${query("q" to "@" + person.target().fullHandle, "resolve" to "true", "type" to "accounts", "limit" to "1")}").fetch(t)["accounts"][0]["id"].str
            Req("$h/api/v1/lists/${l.id}/accounts").post(Body.Form(listOf("account_ids[]" to (id ?: error("${a.host} couldn't find ${person.handle}."))))).fetch(t)
        }
    }

    override suspend fun remove(a: Account, l: UserList, memberRef: String) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/lists/${l.id}/accounts").method("DELETE", Body.Form(listOf("account_ids[]" to memberRef))).fetch(t) }
    }
}

/** Direct messages as Mastodon has them: posts visible only to the people they mention, grouped into conversations. */
class MastodonMessages(private val n: Network) : MessagesPart {
    private fun first(a: Account) = "https://${a.host}/api/v1/conversations?limit=${if (n == Network.Pixelfed) 24 else 40}"

    private suspend fun list(a: Account, t: String) = Req(first(a)).fetch(t).list

    override suspend fun conversations(a: Account, cursor: String?) = Session.withToken(a) { t ->
        // The cursor is the server's own next-page link; it must stay on the account's server, where the token goes.
        val url = cursor?.also { require(it.startsWith("https://${a.host}/")) } ?: first(a)
        val (page, next) = Req(url).fetchPage(t)
        Chunk(page.list.map { c ->
            Conversation(a.key, n, c["id"].str.orEmpty(), c["accounts"].list.map { mastodonPerson(n, a.host, it, a.key) },
                html(c["last_status"]["content"].str), time(c["last_status"]["created_at"].str), c["unread"].bool, anchor = c["last_status"]["id"].str)
        }, next.takeIf { page.list.isNotEmpty() })
    }

    private suspend fun anchor(a: Account, t: String, c: Conversation) = c.anchor ?: list(a, t).firstOrNull { it["id"].str == c.ref }?.get("last_status")?.get("id").str

    /** The whole thread at once: a post's context has no pages. */
    override suspend fun messages(a: Account, c: Conversation, cursor: String?) = Session.withToken(a) { t ->
        val last = anchor(a, t, c) ?: return@withToken Chunk(emptyList(), null)
        val status = Req("https://${a.host}/api/v1/statuses/$last").fetch(t)
        val ctx = Req("https://${a.host}/api/v1/statuses/$last/context").fetch(t)
        Chunk((ctx["ancestors"].list + listOf(status) + ctx["descendants"].list).map { s ->
            Message(s["id"].str.orEmpty(), s["account"]["id"].str == a.extra, html(s["content"].str), time(s["created_at"].str))
        }, null)
    }

    override suspend fun markRead(a: Account, c: Conversation) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/conversations/${c.ref}/read").post(Body.Form(emptyList())).fetch(t) }
    }

    /** A direct message reaches whoever it mentions, as a reply to the conversation's last post. */
    override suspend fun send(a: Account, c: Conversation, text: String) {
        Session.withToken(a) { t ->
            val last = if (c.ref == "new") null else anchor(a, t, c)
            val mentions = c.people.joinToString(" ") { it.handle }
            Req("https://${a.host}/api/v1/statuses").post(Body.Form(listOfNotNull("status" to "$mentions $text", "visibility" to "direct", last?.let { "in_reply_to_id" to it }))).fetch(t)
        }
    }

    override suspend fun start(a: Account, person: Person) = Conversation(a.key, n, "new", listOf(person), "", kotlin.time.Clock.System.now(), false)
}

/** Groups and communities are accounts you follow on the Mastodon API (a Friendica group, a Lemmy community seen from here). */
class MastodonGroups(private val n: Network) : GroupsPart {
    private suspend fun id(a: Account, s: Showcase): String {
        val q = if (s.kind == "group") s.param else "@" + Groups.lemmyName(s)
        return Req("https://${a.host}/api/v2/search?${query("q" to q, "resolve" to "true", "type" to "accounts", "limit" to "1")}").fetch(a.token)["accounts"][0]["id"].str
            ?: error("${a.host} couldn't find ${s.title}.")
    }

    override suspend fun joined(a: Account, s: Showcase) = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/accounts/relationships?${query("id[]" to id(a, s))}").fetch(t)[0].let {
            if (it["following"].bool) Groups.Joined.Yes else if (it["requested"].bool) Groups.Joined.Requested else Groups.Joined.No
        }
    }

    override suspend fun join(a: Account, s: Showcase, on: Boolean) = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/accounts/${id(a, s)}/${if (on) "follow" else "unfollow"}").post(Body.Form(emptyList())).fetch(t).let {
            if (it["following"].bool) Groups.Joined.Yes else if (it["requested"].bool || on) Groups.Joined.Requested else Groups.Joined.No
        }
    }
}

/** Your Mastodon-API profile and follow requests. */
class MastodonAccount(private val n: Network) : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/accounts/update_credentials").method("PATCH", Body.Form(listOf("display_name" to name, "note" to bio))).fetch(t) }
    }

    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        if (avatar == null && banner == null) return
        Session.withToken(a) { t ->
            Req("https://${a.host}/api/v1/accounts/update_credentials").method("PATCH", Body.Multipart(emptyList(), listOfNotNull(
                avatar?.let { FilePart("avatar", "avatar.jpg", Upload("image/jpeg", it)) },
                banner?.let { FilePart("header", "header.jpg", Upload("image/jpeg", it)) },
            ))).fetch(t)
        }
    }

    override suspend fun followRequests(a: Account) = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/follow_requests?limit=${if (n == Network.Pixelfed) 24 else 80}").fetch(t).list.map { mastodonPerson(n, a.host, it, a.key) }
    }

    override suspend fun answer(a: Account, person: Person, accept: Boolean) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/follow_requests/${person.id}/${if (accept) "authorize" else "reject"}").post(Body.Form(emptyList())).fetch(t) }
    }
}

/** OAuth: register this app on the server, send the person to its authorize page, then trade the code for a token. */
class MastodonSignIn(private val n: Network) : SignInPart {
    // Push permission for wake-ups; Pixelfed rejects scopes it doesn't know, so it keeps the three.
    private val scopes = if (n == Network.Pixelfed) "read write follow" else "read write follow push"

    override val browser get() = true

    override suspend fun authorizeUrl(host: String, store: PendingStore): String {
        val app = Req("https://$host/api/v1/apps").post(Body.Form(listOf("client_name" to "MaruMaru", "redirect_uris" to REDIRECT_URI, "scopes" to scopes))).fetch()
        val state = newState()
        store.pending = PendingAuth(n, host, state, app["client_id"].str ?: error("$host didn't register the app."), app["client_secret"].str)
        return "https://$host/oauth/authorize?" + query(
            "client_id" to app["client_id"].str!!, "redirect_uri" to REDIRECT_URI, "response_type" to "code", "scope" to scopes, "state" to state,
        )
    }

    override suspend fun finish(params: io.ktor.http.Parameters, p: PendingAuth): Account {
        params["error"]?.let { error(params["error_description"] ?: "Sign-in was cancelled.") }
        require(params["state"] == p.state) { "That sign-in link doesn't match. Start again." }
        val code = params["code"] ?: error("${p.host} didn't send a sign-in code.")
        val t = Req("https://${p.host}/oauth/token").post(Body.Form(listOf(
            "grant_type" to "authorization_code", "code" to code, "client_id" to p.clientId.orEmpty(),
            "client_secret" to p.clientSecret.orEmpty(), "redirect_uri" to REDIRECT_URI, "scope" to scopes,
        ))).fetch()
        val token = t["access_token"].str ?: error("${p.host} didn't issue a token.")
        val me = Req("https://${p.host}/api/v1/accounts/verify_credentials").fetch(token)
        return Account(n, p.host, "@${me["username"].str}@${p.host}", token, extra = me["id"].str)
    }
}

/** The directories of Mastodon (joinmastodon.org), Pixelfed (pixelfed.org) and Friendica (FediDB), and each server's own details. */
class MastodonDirectory(private val n: Network) : DirectoryPart {
    override val software = when (n) {
        Network.Pixelfed -> setOf("pixelfed")
        Network.Friendica -> setOf("friendica")
        else -> setOf("mastodon", "gotosocial", "akkoma", "pleroma", "hometown", "glitch-soc", "snac")
    }

    override val bigServers = when (n) {
        Network.Pixelfed -> listOf("pixelfed.social", "pixelfed.de", "pixey.org")
        Network.Friendica -> emptyList()
        else -> listOf("mastodon.social", "mastodon.online", "mstdn.social", "mas.to", "mastodon.world", "fosstodon.org", "hachyderm.io", "infosec.exchange", "techhub.social")
    }

    override fun defaultServer(lang: String) = when (n) {
        Network.Pixelfed -> if (lang == "de") "pixelfed.de" else "pixelfed.social"
        Network.Friendica -> "friendica.world"
        else -> mapOf("de" to "norden.social", "fr" to "piaille.fr", "it" to "mastodon.uno", "es" to "masto.es")[lang] ?: "mastodon.world"
    }

    override suspend fun servers(): List<ServerInfo> = when (n) {
        Network.Pixelfed -> Req("https://pixelfed.org/api/v1/servers/all.json?scope=All&country=all&language=all").fetch()["data"].list.map {
            ServerInfo(n, it["domain"].str.orEmpty(), it["domain"].str.orEmpty(), it["short_description"].str.orEmpty(), it["stats"]["user_count"].int,
                it["open_registration"].bool, it["registration_approval_required"].bool, it["header_image"].str, it["languages"].list.mapNotNull { l -> l.str })
        }.sortedByDescending { it.users ?: 0 }
        Network.Friendica -> Servers.forkServers("friendica", 5, n).sortedByDescending { it.users ?: 0 }
        else -> Req("https://api.joinmastodon.org/servers").fetch().list.map {
            ServerInfo(n, it["domain"].str.orEmpty(), it["domain"].str.orEmpty(), it["description"].str.orEmpty().trim(), it["total_users"].int, true,
                it["approval_required"].bool, it["proxied_thumbnail"].str, it["languages"].list.mapNotNull { l -> l.str })
        }
    }

    override suspend fun details(host: String): ServerDetails {
        val h = "https://$host"
        val v2 = runCatching { Req("$h/api/v2/instance").fetch() }.getOrNull()
        if (v2 != null && v2["domain"] != null) return ServerDetails(
            ServerInfo(n, host, v2["title"].str ?: host, v2["description"].str.orEmpty(), v2["usage"]["users"]["active_month"].int,
                v2["registrations"]["enabled"].bool, v2["registrations"]["approval_required"].bool, v2["thumbnail"]["url"].str, v2["languages"].list.mapNotNull { it.str }),
            about = v2["description"].str.orEmpty(), rules = v2["rules"].list.mapNotNull { it["text"].str },
            admin = v2["contact"]["account"]["acct"].str?.let { "@$it" }, contact = v2["contact"]["email"].str?.ifBlank { null }, version = v2["version"].str,
        )
        val v1 = Req("$h/api/v1/instance").fetch()
        return ServerDetails(
            ServerInfo(n, host, v1["title"].str ?: host, v1["short_description"].str.orEmpty(), v1["stats"]["user_count"].int,
                v1["registrations"].bool, v1["approval_required"].bool, v1["thumbnail"].str),
            about = v1["description"].str ?: v1["short_description"].str.orEmpty(), rules = v1["rules"].list.mapNotNull { it["text"].str },
            admin = v1["contact_account"]["acct"].str?.let { "@$it" }, contact = v1["email"].str?.ifBlank { null }, version = v1["version"].str,
        )
    }

    override fun signUpPage(host: String) = if (n == Network.Mastodon) "https://$host/auth/sign_up" else "https://$host/register"
}

/** Mastodon's push subscription: every kind of notification, from anyone (blocks and mutes are applied by the check). */
object MastodonPush : PushPart {
    private val alerts = listOf("mention", "status", "reblog", "follow", "follow_request", "favourite", "poll", "update", "quote")

    override suspend fun subscribe(a: Account, endpoint: String, keys: PushKeys) {
        Session.withToken(a) { t ->
            Req("https://${a.host}/api/v1/push/subscription").post(Body.Form(
                listOf("subscription[endpoint]" to endpoint, "subscription[keys][p256dh]" to keys.p256dh, "subscription[keys][auth]" to keys.auth, "data[policy]" to "all") +
                    alerts.map { "data[alerts][$it]" to "true" },
            )).fetch(t)
        }
    }

    override suspend fun unsubscribe(a: Account, endpoint: String) {
        Session.withToken(a) { t -> delete("https://${a.host}/api/v1/push/subscription", t) }
    }
}

/** Mastodon's streaming API, the user's notification stream. */
object MastodonStream : StreamPart {
    override suspend fun notices(a: Account, onNotice: suspend () -> Unit) {
        httpClient.webSocket("wss://${a.host}/api/v1/streaming?stream=user:notification", request = { header("Authorization", "Bearer ${a.token}") }) {
            for (f in incoming) if (f is io.ktor.websocket.Frame.Text && "\"notification\"" in f.readText()) onNotice()
        }
    }
}

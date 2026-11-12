package app.marumaru

import kotlinx.coroutines.IO

import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText

import kotlinx.serialization.json.JsonElement

/**
 * Hubzilla has no Mastodon API. Signed in, its own API (api/z/1.0) is used with the channel's name and password;
 * signed out, channels and forums are read as public ActivityPub ([Ap]).
 */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
object HubzillaClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val groups get() = HubzillaGroups
    override val account get() = HubzillaAccount
    override val signIn get() = HubzillaSignIn
    override val directory get() = HubzillaDirectory
    override val federation get() = Federation.ActivityPub

    private val caps = Capabilities(reposts = false, maxImages = 1, likes = false)
    override fun capabilities(a: Account?) = caps

    /** The channel name and password sign in to the hub's own API. */
    internal suspend fun signInWith(host: String, user: String, password: String): Account {
        val token = "Basic " + kotlin.io.encoding.Base64.Default.encode("${user.trim()}:$password".encodeToByteArray())
        val me = try {
            Req("https://$host/api/z/1.0/verify").fetch(token)
        } catch (e: HttpError) {
            if (e.code == 401 || e.code == 403) error("Wrong channel name or password.") else throw e
        }
        val nick = me["channel_address"].str ?: user.trim().substringBefore('@')
        return Account(Network.Hubzilla, host, "@$nick@$host", token, extra = nick)
    }

    // ---------- connecting (joining forums and groups) ----------

    private val sessions = SafeMap<String, io.ktor.client.HttpClient>()

    /** Hubzilla's API can't connect to anyone; its web pages can, signed in there with the same channel name and password. */
    private fun web(a: Account): io.ktor.client.HttpClient = sessions.getOrPut(a.key) {
        val client = newCookieClient()
        val (user, password) = kotlin.io.encoding.Base64.Default.decode(a.token.removePrefix("Basic ")).decodeToString().split(':', limit = 2)
        kotlinx.coroutines.runBlocking {
            client.submitForm("https://${a.host}/login", io.ktor.http.Parameters.build {
                append("auth-params", "login"); append("main_login_username", user); append("main_login_password", password); append("main_login_remember", "1")
            })
        }
        client
    }

    private suspend fun webGet(a: Account, path: String): String = web(a).get("https://${a.host}$path").bodyAsText()

    /** Your connection to [url] or [addr] (user@host), if you have one: its abook id. */
    internal suspend fun connection(a: Account, url: String, addr: String): String? = Req("https://${a.host}/api/z/1.0/abook").fetch(a.token).list
        .firstOrNull { it["xchan_url"].str == url || it["xchan_addr"].str.equals(addr, ignoreCase = true) }?.get("abook_id").str

    /** Connects to [addr] (a forum, group or person anywhere your hub reaches). */
    internal suspend fun connect(a: Account, addr: String) {
        val r = runCatching { json.parseToJsonElement(webGet(a, "/follow?${query("url" to addr, "interactive" to "0")}")) }.getOrNull()
        if (r == null) { sessions.remove(a.key); error("${a.host} refused. Try again.") }
        if (!r["success"].bool) error(r["message"].str?.ifBlank { null } ?: "${a.host} couldn't connect to $addr.")
    }

    /** Drops your connection [abookId]. */
    internal suspend fun disconnect(a: Account, abookId: String) { webGet(a, "/connedit/$abookId/drop") }

    /** Your network stream, newest first, 30 items a page; [cursor] is how many were already shown. */
    override suspend fun home(a: Account, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val items = Req("https://${a.host}/api/z/1.0/network/stream?start=$start&records=60").fetch(a.token).list
        return Page(posts(items, a), (start + 60).toString().takeIf { items.isNotEmpty() })
    }

    /** The whole conversation [p] belongs to. */
    internal suspend fun ownThread(a: Account, p: Post): Thread {
        val all = Req("https://${a.host}/api/z/1.0/item/full?${query("mid" to (p.threadId ?: p.nativeId))}").fetch(a.token).list.mapNotNull { item(it, a) }
        val top = all.firstOrNull { !it.isReply } ?: p
        val depth = mutableMapOf(top.nativeId to 0)
        val replies = all.filter { it.isReply }.sortedBy { it.createdAt }.map { r ->
            val d = (depth[parentOf[r.nativeId] ?: top.nativeId] ?: 0) + 1
            depth[r.nativeId] = d
            r to d.coerceAtMost(6)
        }
        return Thread(emptyList(), top, replies)
    }

    /** Which post each reply answers, from the last items read (Post has no field for a reply's direct parent). */
    private val parentOf = SafeMap<String, String>()

    /** One picture at most: the hub's API takes a single "media" file. */
    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? {
        val fields = buildList {
            add("body" to d.text)
            d.title?.takeIf { it.isNotBlank() }?.let { add("title" to it) }
            d.replyTo?.let { add("parent_mid" to it.nativeId) }
        }
        val first = d.images.firstOrNull()
        Req("https://${a.host}/api/z/1.0/item/update").post(
            if (first == null) Body.Form(fields) else Body.Multipart(fields, listOf(FilePart("media", "image.jpg", Upload("image/jpeg", first.bytes)))),
        ).fetch(a.token)
        return null
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) = error("Hubzilla posts can't be edited from here")
    override suspend fun delete(a: Account, p: Post) = error("Delete it on ${a.host}.")

    override suspend fun resolvePost(a: Account, p: Post): String = if (p.host == a.host) p.nativeId else error("${a.host} couldn't find this post.")

    override suspend fun findPerson(host: String, handle: String, via: String?) =
        ProfileRef(Network.Hubzilla, host, "https://$host/channel/${handle.removePrefix("@").substringBefore('@')}", null)

    override suspend fun like(a: Account, p: Post, on: Boolean): Post =
        error("Hubzilla doesn't let apps like posts. Like it from another fediverse account, or on ${a.host}.")
    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = error("${p.sourceName} doesn't have reposts.")
    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = error("You can't follow people on ${networkName(a.network, a.host)} from here.")

    /** Hubzilla has no public timeline: the newest posts from its busiest public forums. */
    override suspend fun popular(host: String, a: Account?, cursor: String?) = Groups.hubzillaPublic(cursor)

    /** Its public forums stand in for the hub. */
    override suspend fun local(host: String, a: Account?, cursor: String?) =
        if (cursor == null) Groups.hubzillaPublic(null).let { p -> p.copy(posts = p.posts.filter { it.host == host }, next = null) } else Page(emptyList(), null)

    override suspend fun feeds(a: Account) = emptyList<FeedSource>()
    override suspend fun feed(f: FeedSource, a: Account, cursor: String?) = home(a, cursor)
    override suspend fun ownId(a: Account) = "https://${a.host}/channel/${a.extra}"

    /** Signed in on the post's hub, the whole conversation from its API; otherwise its ActivityPub replies. */
    override suspend fun thread(p: Post, a: Account?): Thread =
        if (a != null && a.network == Network.Hubzilla && a.host == p.host) ownThread(a, p)
        else Thread(emptyList(), p, runCatching { Ap.replies(p.nativeId, p.network) }.getOrDefault(emptyList()).map { it to 1 })

    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?) = emptyList<Pair<Post, Int>>() to null

    /** Channels are read as public ActivityPub actors. */
    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean) = Social.apProfile(ref, withPosts)
    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?) = Ap.outbox(ref.id, ref.network, cursor, topOnly = false)

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?) = Page(emptyList(), null)
    override suspend fun searchPeople(host: String, a: Account?, q: String) = emptyList<Person>()
    override suspend fun notifications(a: Account, older: Notice?) = emptyList<Notice>()

    // ---------- Discover ----------

    override val showcaseTitle get() = "Groups"

    /** No public timeline or trends: its public forums, and their newest posts. */
    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val forums = b.soon(emptyList()) { Groups.hubzilla(null) }
        val first = b.soon(Page(emptyList(), null)) { Groups.hubzillaPublic(null) }
        return { DiscoverPage(showcases = forums.get(), posts = first.get().posts, next = first.get().next) }
    }

    override suspend fun searchShowcases(host: String, a: Account?, q: String) = Groups.hubzilla(q)

    /** Top posts from a page of stream items, with how many replies each has among them. */
    private fun posts(items: List<JsonElement>, a: Account): List<Post> {
        val all = items.mapNotNull { item(it, a) }
        val replies = all.filter { it.isReply }.groupingBy { it.threadId }.eachCount()
        return all.filter { !it.isReply }.map { it.copy(replies = replies[it.nativeId] ?: 0) }
    }

    /** One Hubzilla item; null for likes, follows and other activities that aren't posts. */
    fun item(i: JsonElement, a: Account): Post? {
        val verb = i["verb"].str.orEmpty().substringAfterLast('/').lowercase()
        if (verb !in setOf("post", "create", "update", "share", "")) return null
        val mid = i["message_id"].str ?: return null
        val top = i["message_top"].str ?: mid
        i["message_parent"].str?.let { parentOf[mid] = it }
        val author = i["author"]
        val owner = i["owner"]
        val (body, media) = bbcode(i["body"].str.orEmpty())
        if (body.isBlank() && media.isEmpty()) return null
        val address = author["address"].str.orEmpty()
        return Post(
            id = "${Network.Hubzilla.name}:$mid",
            network = Network.Hubzilla,
            author = author["name"].str ?: address,
            handle = "@$address",
            avatar = author["photo"]["src"].str,
            createdAt = time(i["created"].str?.replace(' ', 'T')),
            text = html(body),
            body = body,
            format = TextFormat.Html,
            title = i["title"].str?.ifBlank { null },
            cw = i["summary"].str?.let(::html)?.ifBlank { null },
            nsfw = i["flags"].list.any { it.str == "nsfw" },
            media = media,
            url = i["permalink"].str ?: mid,
            isReply = mid != top,
            threadId = top,
            // A post in a forum is written by its member and owned by the forum.
            repostBy = owner["name"].str?.takeIf { owner["address"].str != address },
            nativeId = mid,
            host = a.host,
            via = a.key,
            authorId = author["url"].str.orEmpty(),
        )
    }

    private val tag = Regex("""\[(/?)(b|i|u|s|code|quote|h[1-6]|list|ul|ol|\*|li)(=[^\]]*)?]""", RegexOption.IGNORE_CASE)
    private val link = Regex("""\[(?:url|zrl)=([^\]]+)](.*?)\[/(?:url|zrl)]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val bareLink = Regex("""\[(?:url|zrl)](.*?)\[/(?:url|zrl)]""", RegexOption.IGNORE_CASE)
    private val picture = Regex("""\[(img|zmg|video|zvideo)(?:=[^\]]*)?](.*?)\[/\1]""", RegexOption.IGNORE_CASE)
    private val share = Regex("""\[share[^\]]*](.*?)\[/share]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Hubzilla's BBCode as HTML, with its pictures and videos taken out as media. */
    fun bbcode(src: String): Pair<String, List<Media>> {
        val media = mutableListOf<Media>()
        var s = src.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        s = picture.replace(s) { m ->
            val video = m.groupValues[1].lowercase().endsWith("video")
            media += Media(m.groupValues[2].trim().replace("&amp;", "&"), null, null, video = video)
            ""
        }
        s = share.replace(s) { "<blockquote>${it.groupValues[1]}</blockquote>" }
        s = link.replace(s) { "<a href=\"${it.groupValues[1]}\">${it.groupValues[2]}</a>" }
        s = bareLink.replace(s) { "<a href=\"${it.groupValues[1]}\">${it.groupValues[1]}</a>" }
        s = tag.replace(s) { m ->
            val close = m.groupValues[1] == "/"
            when (val t = m.groupValues[2].lowercase()) {
                "*", "li" -> if (close) "</li>" else "<li>"
                "list", "ul" -> if (close) "</ul>" else "<ul>"
                "code" -> if (close) "</code></pre>" else "<pre><code>"
                "quote" -> if (close) "</blockquote>" else "<blockquote>"
                else -> if (close) "</$t>" else "<$t>"
            }
        }
        return s.trim().replace("\n", "<br>") to media
    }
}

/** Joining forums and groups: a connection, made through the hub's web pages (its API can't connect). */
object HubzillaGroups : GroupsPart {
    override suspend fun joined(a: Account, s: Showcase) = if (HubzillaClient.connection(a, s.param, s.name) != null) Groups.Joined.Yes else Groups.Joined.No

    override suspend fun join(a: Account, s: Showcase, on: Boolean): Groups.Joined {
        val have = HubzillaClient.connection(a, s.param, s.name)
        if (on && have == null) HubzillaClient.connect(a, s.name.ifBlank { s.param })
        if (!on && have != null) HubzillaClient.disconnect(a, have)
        // A private forum's admins still have to accept you; Hubzilla's API doesn't say when they have.
        return if (!on) Groups.Joined.No else if (have == null && Groups.isLocked(s)) Groups.Joined.Requested else Groups.Joined.Yes
    }
}

object HubzillaSignIn : SignInPart {
    override suspend fun signIn(host: String, user: String, password: String, code: String?) = HubzillaClient.signInWith(host, user, password)
}

/** Hubs from FediDB. */
object HubzillaDirectory : DirectoryPart {
    override val software = setOf("hubzilla")
    override fun defaultServer(lang: String) = "hub.netzgemeinde.eu"
    override suspend fun servers() = Servers.forkServers("hubzilla", 3, Network.Hubzilla).sortedByDescending { it.users ?: 0 }
    override suspend fun details(host: String) = Servers.nodeinfoDetails(Network.Hubzilla, host)
    override fun signUpPage(host: String) = "https://$host/register"
}

/** The hub's API can't change your profile; that's done on the hub. */
object HubzillaAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) = error("Edit your Hubzilla profile on ${a.host}.")
    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) = error("Change your Hubzilla pictures on ${a.host}.")
}

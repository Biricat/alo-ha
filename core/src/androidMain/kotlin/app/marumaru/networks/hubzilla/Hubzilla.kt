package app.marumaru.networks.hubzilla

import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.platform.base64Decode
import app.marumaru.platform.base64Encode
import app.marumaru.features.Draft
import app.marumaru.features.Thread
import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.net.HttpError
import app.marumaru.net.Page
import app.marumaru.net.bool
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.http
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.postMultipart
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.activitypub.Ap
import kotlinx.serialization.json.JsonElement
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Hubzilla has no Mastodon API. Signed in, its own API (api/z/1.0) is used with the channel's name and password;
 * signed out, channels and forums are read as public ActivityPub ([Ap]). Blocking; run on Dispatchers.IO.
 */
object Hubzilla {
    fun signIn(host: String, user: String, password: String): Account {
        val token = "Basic " + base64Encode("${user.trim()}:$password".encodeToByteArray())
        val me = try {
            get("https://$host/api/z/1.0/verify", token)
        } catch (e: HttpError) {
            if (e.code == 401 || e.code == 403) error("Wrong channel name or password.") else throw e
        }
        val nick = me["channel_address"].str ?: user.trim().substringBefore('@')
        return Account(Network.Hubzilla, host, "@$nick@$host", token, extra = nick)
    }

    // ---------- connecting (joining forums and groups) ----------

    private val sessions = java.util.concurrent.ConcurrentHashMap<String, OkHttpClient>()

    /** Hubzilla's API can't connect to anyone; its web pages can, signed in there with the same channel name and password. */
    private fun web(a: Account): OkHttpClient = sessions.getOrPut(a.key) {
        val jar = object : CookieJar {
            val kept = mutableListOf<Cookie>()
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(kept) { kept.removeAll { k -> cookies.any { it.name == k.name } }; kept += cookies; Unit }
            override fun loadForRequest(url: HttpUrl) = synchronized(kept) { kept.toList() }
        }
        val client = http.newBuilder().cookieJar(jar).build()
        val (user, password) = base64Decode(a.token.removePrefix("Basic ")).decodeToString().split(':', limit = 2)
        client.newCall(Request.Builder().url("https://${a.host}/login").post(
            FormBody.Builder().add("auth-params", "login").add("main_login_username", user).add("main_login_password", password).add("main_login_remember", "1").build()
        ).build()).execute().close()
        client
    }

    private fun webGet(a: Account, path: String): String = web(a).newCall(Request.Builder().url("https://${a.host}$path").build()).execute().use { it.body.string() }

    /** Your connection to [url] or [addr] (user@host), if you have one: its abook id. */
    fun connection(a: Account, url: String, addr: String): String? = get("https://${a.host}/api/z/1.0/abook", a.token).list
        .firstOrNull { it["xchan_url"].str == url || it["xchan_addr"].str.equals(addr, ignoreCase = true) }?.get("abook_id").str

    /** Connects to [addr] (a forum, group or person anywhere your hub reaches). */
    fun connect(a: Account, addr: String) {
        val r = runCatching { json.parseToJsonElement(webGet(a, "/follow?${query("url" to addr, "interactive" to "0")}")) }.getOrNull()
        if (r == null) { sessions.remove(a.key); error("${a.host} refused. Try again.") }
        if (!r["success"].bool) error(r["message"].str?.ifBlank { null } ?: "${a.host} couldn't connect to $addr.")
    }

    /** Drops your connection [abookId]. */
    fun disconnect(a: Account, abookId: String) { webGet(a, "/connedit/$abookId/drop") }

    /** Your network stream, newest first, 30 items a page; [cursor] is how many were already shown. */
    fun home(a: Account, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val items = get("https://${a.host}/api/z/1.0/network/stream?start=$start&records=60", a.token).list
        return Page(posts(items, a), (start + 60).toString().takeIf { items.isNotEmpty() })
    }

    /** The whole conversation [p] belongs to. */
    fun thread(a: Account, p: Post): Thread {
        val all = get("https://${a.host}/api/z/1.0/item/full?${query("mid" to (p.threadId ?: p.nativeId))}", a.token).list.mapNotNull { item(it, a) }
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
    private val parentOf = ConcurrentHashMap<String, String>()

    fun publish(a: Account, d: Draft, replyTo: Post?) {
        val fields = buildList {
            add("body" to d.text)
            d.title?.takeIf { it.isNotBlank() }?.let { add("title" to it) }
            replyTo?.let { add("parent_mid" to it.nativeId) }
        }
        val url = "https://${a.host}/api/z/1.0/item/update"
        val first = d.images.firstOrNull()
        if (first == null) postForm(url, *fields.toTypedArray(), token = a.token)
        else postMultipart(url, fields, first.bytes, "image.jpg", a.token, fileField = "media")
    }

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

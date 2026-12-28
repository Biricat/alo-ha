package app.marumaru.networks.private

import app.marumaru.config.Brand
import app.marumaru.i18n.uiText
import app.marumaru.platform.synchronized
import app.marumaru.net.toRequestBody
import app.marumaru.net.toMediaType
import app.marumaru.net.execute
import app.marumaru.net.Request
import kotlin.concurrent.Volatile
import app.marumaru.model.Epoch
import app.marumaru.config.AppConfig
import app.marumaru.features.Profile
import app.marumaru.features.Thread
import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.Reaction
import app.marumaru.model.cleanHost
import app.marumaru.model.serverAuthority
import app.marumaru.net.HttpError
import app.marumaru.net.Page
import app.marumaru.net.bool
import app.marumaru.net.delete
import app.marumaru.net.enc
import app.marumaru.net.float
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.normalizedServer
import app.marumaru.net.post
import app.marumaru.net.postMultipart
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.net.time
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Private networks: anyone's own social network, added in Alo-ha by its address. The server implements
 * Alo-ha's small open API (docs/private-networks.md) and describes itself at `/.well-known/alo-ha.json`.
 *
 * Nothing from a private network is federated, listed in a directory, shared to other networks or sent to AI.
 */
@Serializable
data class NetManifest(
    @SerialName("alo-ha") val version: Int = 1,
    val name: String,
    val icon: String? = null,
    /** Where the API lives; defaults to https://<domain>/alo-ha/v1. */
    val api: String = "",
    /** "open", "invite" (sign-up needs a code), or "closed" (accounts are made elsewhere). */
    val signup: String = "invite",
    /** Optional features the server has: "media", "reply-media", "notifications", "remove-replies", "edit", "reset-password". */
    val features: List<String> = emptyList(),
    /** Who a new post can be for, if the network has a choice; the person's default comes from GET /me. */
    val audiences: List<NetAudience> = emptyList(),
    /** The most characters a post can have, if there's a limit. */
    val maxLength: Int? = null,
) {
    fun has(feature: String) = feature in features

    /** A network that emails codes knows people's addresses, so they can sign in with them too. */
    val signInWith get() = if (has("reset-password")) "Username or email" else "Username"
}

@Serializable
data class NetAudience(val id: String, val label: String)

object PrivateNet {
    private val manifests = HashMap<String, NetManifest>()

    /** For skipping previews only. A normalized match must never grant access to credentials. */
    fun privateImageServer(server: String) = imageSessions.keys.any { normalizedServer(it) == server }

    // Shared by the cache and the network client. A queued image must never pick up a different
    // account's credentials if someone signs out or changes accounts before the transfer starts.
    const val IMAGE_SESSION_HEADER = "X-Aloha-Image-Session"
    private class ImageSession(val token: String, val id: String = kotlin.uuid.Uuid.random().toString())
    // An unscoped request may use the only reader on a host. Invalidate that choice whenever
    // the set of readers changes. A named reader keeps their own independent, opaque session.
    private class Readers(val named: Map<String, ImageSession>, val id: String = kotlin.uuid.Uuid.random().toString())
    @Volatile private var imageSessions = emptyMap<String, Readers>()

    private fun authority(host: String) = host.lowercase().removeSuffix(":443")

    fun imageSession(host: String, account: String? = null): String? {
        val readers = imageSessions[authority(host)] ?: return null
        return if (account == null) readers.id else readers.named[account]?.id
    }

    fun hasImageSession(host: String, session: String): Boolean {
        val readers = imageSessions[authority(host)] ?: return false
        return readers.id == session || readers.named.values.any { it.id == session }
    }

    /** The memory cache can evict obsolete entries without dropping another signed-in reader. */
    fun activeImageSessions(): Set<String> = buildSet {
        for (readers in imageSessions.values) {
            add(readers.id)
            readers.named.values.forEach { add(it.id) }
        }
    }

    /** The platform strips the internal session header before sending the request. */
    fun imageToken(host: String, https: Boolean, session: String? = imageSession(host)): String? {
        if (!https || session == null) return null
        val readers = imageSessions[authority(host)] ?: return null
        return if (readers.id == session) readers.named.values.singleOrNull()?.token
        else readers.named.values.firstOrNull { it.id == session }?.token
    }

    fun useAccounts(accounts: List<Account>) {
        val old = imageSessions
        imageSessions = accounts.filter { it.network == Network.Private }.groupBy { authority(it.host) }.mapValues { (host, users) ->
            val before = old[host]
            val named = users.associate { a ->
                a.key to (before?.named?.get(a.key)?.takeIf { it.token == a.token } ?: ImageSession(a.token))
            }
            before?.takeIf { it.named == named } ?: Readers(named)
        }
        // Names for headers and labels before any request has been made.
        accounts.filter { it.network == Network.Private && manifest(it.host) == null }.forEach { a -> a.extra?.let { runCatching { remember(a.host, parse(it)) } } }
    }

    /** Ktor's URLBuilder reports 0 when the HTTPS URL omits its port. */
    internal fun imageToken(host: String, port: Int, https: Boolean, session: String?): String? {
        val authority = if (port == 0 || port == 443) host else "$host:$port"
        return imageToken(authority, https, session)
    }

    private val jsonType = "application/json".toMediaType()

    /** [api]: where the API is when [text] doesn't say; accounts saved before the app was renamed mean the old address. */
    fun parse(text: String, api: String = "/marumaru/v1"): NetManifest =
        json.decodeFromString(NetManifest.serializer(), text).let { if (it.api.isBlank()) it.copy(api = api) else it }

    fun remember(host: String, m: NetManifest) = synchronized(manifests) { manifests[host] = m }
    fun manifest(host: String): NetManifest? = synchronized(manifests) { manifests[host] }
    fun of(a: Account): NetManifest = manifest(a.host) ?: parse(a.extra ?: error("No description for ${a.host}.")).also { remember(a.host, it) }

    /** Reads `/.well-known/alo-ha.json` (or marumaru.json, its old name) from [input]: a domain, a URL or an invite link. */
    fun discover(input: String): Pair<String, NetManifest> {
        val (host, manifest) = readManifest(input)
        remember(host, manifest)
        return host to manifest
    }

    internal fun readManifest(input: String): Pair<String, NetManifest> {
        val host = hostOf(input)
        check(host.isNotEmpty()) { uiText.invalidServerAddress }
        if (!canAdd(host)) error("${Brand.NAME} only signs in to $ownName.")
        val m = listOf("alo-ha", "marumaru").firstNotNullOfOrNull { name ->
            execute(Request.Builder().url("https://$host/.well-known/$name.json").noRedirects().header("User-Agent", AppConfig.USER_AGENT).build()).use {
                // Some servers answer any address with a web page, so what comes back has to read as a description.
                if (it.isSuccessful) runCatching { parse(it.body.string(), api = "/$name/v1") }.getOrNull() else null
            }
        } ?: error("$host isn't set up for ${Brand.NAME}.")
        base(m, host) // Fail before displaying the server's sign-in form.
        return host to m
    }

    fun hostOf(input: String): String {
        val value = input.trim()
        if (value.startsWith("http://", ignoreCase = true) || value.any { it.isWhitespace() || it.isISOControl() || it in "\\#" }) return ""
        return cleanHost(value)
    }

    /** Whether people can add the network at [address] in this app: any, or only the app's own ([Brand.PRIVATE_SERVER]). */
    fun canAdd(address: String): Boolean {
        val host = hostOf(address)
        return host.isNotEmpty() && (Brand.PRIVATE_NETWORKS || host == Brand.PRIVATE_SERVER)
    }

    /** The network parameter of a deep link is a bare server, never a URL or invite code. */
    fun invitedHost(network: String): String? = serverAuthority(network).takeIf(::canAdd)

    /** The app's own network's name: what it calls itself, once it has answered. */
    val ownName get() = manifest(Brand.PRIVATE_SERVER)?.name ?: Brand.PRIVATE_NAME

    /** The invite code in a link like `https://friends.example/join?code=ABC` or `…/invite/ABC`. */
    fun inviteIn(input: String): String? =
        Regex("""[?&](?:code|invite)=([^&#\s]+)""").find(input)?.groupValues?.get(1)
            ?: Regex("""/(?:join|invite)/([^/?#\s]+)""").find(input)?.groupValues?.get(1)

    /** Always rebuild the origin from the account, even when restoring an older saved description. */
    fun base(m: NetManifest, host: String): String {
        val server = serverAuthority(host)
        check(server.isNotEmpty()) { uiText.invalidServerAddress }
        val api = m.api
        val problem = "The network must use an HTTPS API on $server."
        check(api.none { it.isISOControl() || it.isWhitespace() || it in "\\?#" }) { problem }
        val path = if (api.startsWith('/')) api else {
            check(api.startsWith("https://", ignoreCase = true)) { problem }
            val address = api.drop(8)
            val target = serverAuthority(address.substringBefore('/'))
            check(authority(target) == authority(server)) { problem }
            "/" + address.substringAfter('/', "")
        }
        check(!path.startsWith("//")) { problem }
        return "https://$server" + path.trimEnd('/')
    }

    private fun url(a: Account, path: String) = base(of(a), a.host) + path

    // ---------- reading ----------

    /** A post or reply as the API sends it (see the spec). */
    fun post(host: String, via: String, e: JsonElement): Post {
        val id = e["id"].str.orEmpty()
        val author = e["author"]
        val handle = "@" + (author["username"].str ?: "someone")
        return Post(
            id = "pn:$host:$id",
            network = Network.Private,
            author = author["name"].str?.ifBlank { null } ?: handle.removePrefix("@"),
            handle = handle,
            avatar = author["avatar"].str?.let { absolute(it, host) },
            createdAt = runCatching { time(e["created"].str) }.getOrDefault(Epoch),
            text = e["text"].str.orEmpty(),
            cw = e["cw"].str?.ifBlank { null },
            media = e["media"].list.mapNotNull { x ->
                val u = x["url"].str?.let { absolute(it, host) } ?: return@mapNotNull null
                // A picture file is a picture, whatever the type says.
                val picture = Regex("""\.(jpe?g|png|webp|gif|heic|avif)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u)
                Media(u, x["thumb"].str?.let { absolute(it, host) }, x["width"].float?.let { w -> x["height"].float?.takeIf { it > 0 }?.let { w / it } },
                    video = x["type"].str == "video" && !picture, alt = x["alt"].str)
            },
            replies = e["replies"].int,
            appreciations = e["likes"].int,
            liked = e["liked"].bool,
            isReply = e["replyTo"].str != null,
            threadId = e["replyTo"].str,
            nativeId = id,
            host = host,
            via = via,
            authorId = author["id"].str.orEmpty(),
            // No public link: private posts can't be shared out.
            url = null,
        )
    }

    fun person(host: String, via: String, e: JsonElement) = Person(
        Network.Private, e["id"].str.orEmpty(), e["name"].str?.ifBlank { null } ?: e["username"].str.orEmpty(), "@" + e["username"].str.orEmpty(),
        e["avatar"].str?.let { absolute(it, host) }, host, bio = e["bio"].str.orEmpty(),
        followers = e["followers"].int, following = e["following"].int, posts = e["posts"].int,
        isFollowing = e["followed"]?.let { it.bool }, via = via,
    )

    /** Media may use short-lived HTTPS URLs. Never pass another scheme to the platform's players. */
    internal fun absolute(u: String, host: String): String? {
        if (u.startsWith("//") || u.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
        val url = if (u.startsWith('/')) "https://$host$u" else u
        return url.takeIf { it.startsWith("https://", ignoreCase = true) && cleanHost(it).isNotEmpty() }
    }

    /** `{items, next}` pages; [path] gets the cursor appended. */
    fun page(a: Account, path: String, cursor: String?, reader: kotlinx.coroutines.Job? = null): Page {
        val r = get(url(a, path + (if ('?' in path) "&" else "?") + "limit=30" + (cursor?.let { "&cursor=" + enc(it) } ?: "")), a.token, reader = reader)
        return Page(r["items"].list.map { post(a.host, a.key, it) }, r["next"].str?.takeIf { it.isNotBlank() && it != cursor })
    }

    /** Posts by people you follow there (and your own): goes into Following. */
    fun feed(a: Account, cursor: String?, reader: kotlinx.coroutines.Job? = null) = page(a, "/feed", cursor, reader)

    /** Every post on the network, newest first: the network's own Home tab. */
    fun everything(a: Account, cursor: String?) = page(a, "/posts", cursor)

    fun thread(a: Account, p: Post): Thread {
        val r = get(url(a, "/posts/${enc(p.nativeId)}/thread"), a.token)
        val focus = r["post"]?.let { post(a.host, a.key, it) } ?: p
        // Replies come flat, each naming what it answers; depth follows those links.
        val replies = r["replies"].list.map { post(a.host, a.key, it) }
        return Thread(r["ancestors"].list.map { post(a.host, a.key, it) }, focus, orderedReplies(focus.nativeId, replies))
    }

    /** Visit each reply once, without recursing even on very long or cyclic threads. */
    internal fun orderedReplies(root: String, replies: List<Post>): List<Pair<Post, Int>> {
        val children = replies.sortedBy { it.createdAt }.groupBy { it.threadId }
        val seen = mutableSetOf(root)
        val result = mutableListOf<Pair<Post, Int>>()
        val pending = ArrayDeque<Pair<Post, Int>>()
        fun addChildren(parent: String, depth: Int) {
            children[parent]?.asReversed()?.forEach { pending.addLast(it to depth) }
        }
        addChildren(root, 1)
        while (pending.isNotEmpty()) {
            val entry = pending.removeLast()
            val (reply, depth) = entry
            if (!seen.add(reply.nativeId)) continue
            result += entry
            addChildren(reply.nativeId, depth + 1)
        }
        // Missing parents and disconnected cycles still have readable text.
        replies.forEach { if (seen.add(it.nativeId)) result += it to 1 }
        return result
    }

    fun profile(a: Account, id: String): Profile =
        Profile(person(a.host, a.key, get(url(a, "/people/${enc(id)}"), a.token)), page(a, "/people/${enc(id)}/posts", null).posts)

    /** Newest first; with [before], only older ones (paging back). */
    fun notifications(a: Account, before: Instant? = null): List<Notice> {
        if (!of(a).has("notifications")) return emptyList()
        return get(url(a, "/notifications?limit=30" + (before?.let { "&before=${enc(it.toString())}" } ?: "")), a.token)["items"].list.map { e ->
            val kind = when (e["type"].str) {
                "reply" -> NoticeKind.Reply
                "like" -> NoticeKind.Reaction
                "follow" -> NoticeKind.Follow
                "mention" -> NoticeKind.Mention
                else -> NoticeKind.Other
            }
            val p = e["post"]?.takeIf { it is JsonObject }?.let { post(a.host, a.key, it) }
            Notice("${a.key}:${e["id"].str}", Network.Private, kind, e["who"]?.takeIf { it is JsonObject }?.let { person(a.host, a.key, it) },
                e["text"].str ?: p?.text.orEmpty(), runCatching { time(e["created"].str) }.getOrDefault(Epoch), p)
        }
    }

    /** Who you are there; [Person.id] is what the network's /people routes take. */
    fun me(a: Account): Person = person(a.host, a.key, get(url(a, "/me"), a.token))

    /** Your default audience for new posts there, if the network has audiences. */
    fun defaultAudience(a: Account): String? = of(a).audiences.takeIf { it.isNotEmpty() }?.let { list ->
        get(url(a, "/me"), a.token)["audience"].str?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
    }

    fun updateProfile(a: Account, name: String, bio: String) {
        send(url(a, "/me"), "PATCH", buildJsonObject { put("name", name); put("bio", bio) }.toString().toRequestBody(jsonType), a.token)
    }

    fun uploadAvatar(a: Account, jpeg: ByteArray) {
        postMultipart(url(a, "/me/avatar"), emptyList(), jpeg, "avatar.jpg", a.token)
    }

    // ---------- writing ----------

    fun publish(a: Account, text: String, replyTo: Post?, cw: String?, media: List<String>, audience: String? = null) = post(
        url(a, "/posts"),
        buildJsonObject {
            put("text", text)
            replyTo?.let { put("replyTo", it.nativeId) }
            cw?.let { put("cw", it) }
            if (replyTo == null) audience?.let { put("audience", it) }
            if (media.isNotEmpty()) putJsonArray("media") { media.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        },
        a.token,
    )

    /** Uploads a picture or video; returns its id for [publish]. */
    fun upload(a: Account, bytes: ByteArray, mime: String, alt: String?): String {
        if (!of(a).has("media")) error("${of(a).name} doesn't take pictures.")
        val r = postMultipart(url(a, "/media"), listOfNotNull(alt?.let { "alt" to it }), bytes, "upload", a.token)
        return r["id"].str ?: error("Upload failed.")
    }

    fun delete(a: Account, p: Post) = delete(url(a, "/posts/${enc(p.nativeId)}"), a.token)

    /** Changes your post's text (needs the network's "edit" feature). */
    fun edit(a: Account, p: Post, text: String, cw: String?) {
        if (!of(a).has("edit")) error("${of(a).name} doesn't let you edit posts.")
        send(url(a, "/posts/${enc(p.nativeId)}"), "PATCH", buildJsonObject { put("text", text); cw?.let { put("cw", it) } }.toString().toRequestBody(jsonType), a.token)
    }

    fun setLiked(a: Account, p: Post, on: Boolean) {
        val u = url(a, "/posts/${enc(p.nativeId)}/like")
        if (on) post(u, JsonObject(emptyMap()), a.token) else delete(u, a.token)
    }

    /** Who [personId] follows, or who follows them: `{items: [Person], next}`. */
    fun connections(a: Account, personId: String, following: Boolean, cursor: String?): Pair<List<Person>, String?> {
        val r = get(url(a, "/people/${enc(personId)}/${if (following) "following" else "followers"}?limit=50" + (cursor?.let { "&cursor=${enc(it)}" } ?: "")), a.token)
        return r["items"].list.map { person(a.host, a.key, it) } to r["next"].str?.takeIf { it.isNotBlank() && it != cursor }
    }

    fun follow(a: Account, personId: String, on: Boolean) {
        val u = url(a, "/people/${enc(personId)}/follow")
        if (on) post(u, JsonObject(emptyMap()), a.token) else delete(u, a.token)
    }

    /** Takes [reply] off your post (comment rules), where the server allows it. */
    fun removeReply(a: Account, reply: Post): Boolean {
        if (!of(a).has("remove-replies")) return false
        delete(url(a, "/posts/${enc(reply.nativeId)}"), a.token)
        return true
    }

    // ---------- accounts ----------

    /** Signs in, or with [invite] non-null signs up; returns the account. */
    /** Has the network email a code for [resetPassword] to [username]'s address. It doesn't say whether there is such an account. */
    fun sendCode(host: String, m: NetManifest, username: String) {
        post(base(m, host) + "/password/code", buildJsonObject { put("username", username.removePrefix("@").trim()) })
    }

    fun resetPassword(host: String, m: NetManifest, username: String, code: String, password: String) {
        post(base(m, host) + "/password/reset", buildJsonObject {
            put("username", username.removePrefix("@").trim()); put("code", code.trim()); put("password", password)
        })
    }

    fun authenticate(host: String, m: NetManifest, username: String, password: String, signUp: Boolean, invite: String?): Account {
        val body = buildJsonObject {
            put("username", username.removePrefix("@").trim()); put("password", password)
            if (signUp) invite?.takeIf { it.isNotBlank() }?.let { put("invite", it.trim()) }
        }
        val r = execute(
            Request.Builder().url(base(m, host) + if (signUp) "/signup" else "/login").post(body.toString().toRequestBody(jsonType))
                .header("User-Agent", AppConfig.USER_AGENT).build(),
        ).use { res ->
            val text = res.body.string()
            val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull()
            if (!res.isSuccessful) throw HttpError(res.code, text, parsed["error"].str ?: parsed["message"].str ?: "HTTP ${res.code}")
            parsed
        }
        val token = r["token"].str ?: error("${m.name} didn't send back a sign-in token.")
        val me = r["user"]?.let { person(host, "", it) }
        return Account(Network.Private, host, me?.handle ?: "@${username.removePrefix("@")}", token, extra = json.encodeToString(NetManifest.serializer(), m))
    }
}

/** What to call where a post or person lives: the network, or for a private network its own name (or address). */
fun networkName(n: Network, host: String) = if (n == Network.Private) PrivateNet.manifest(host)?.name ?: host else n.label
val Post.sourceName get() = networkName(network, host)

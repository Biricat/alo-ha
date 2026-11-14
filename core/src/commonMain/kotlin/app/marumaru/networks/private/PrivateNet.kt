package app.marumaru

import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Private networks: anyone's own social network, added in Hiroba by its address. The server implements
 * Hiroba's small open API (docs/private-networks.md) and describes itself at `/.well-known/marumaru.json`.
 *
 * Nothing from a private network is federated, listed in a directory, shared to other networks or sent to AI.
 */
@Serializable
data class NetManifest(
    @SerialName("marumaru") val version: Int = 1,
    val name: String,
    val icon: String? = null,
    /** Where the API lives; defaults to https://<domain>/marumaru/v1. */
    val api: String = "",
    /** "open", "invite" (sign-up needs a code), or "closed" (accounts are made elsewhere). */
    val signup: String = "invite",
    /** Optional features the server has: "media", "notifications", "remove-replies". */
    val features: List<String> = emptyList(),
    /** Who a new post can be for, if the network has a choice; the person's default comes from GET /me. */
    val audiences: List<NetAudience> = emptyList(),
) {
    fun has(feature: String) = feature in features
}

@Serializable
data class NetAudience(val id: String, val label: String)

object PrivateNet : NetworkClient, Timeline {
    override val timeline get() = this
    override val account get() = PrivateAccount
    override val federation get() = Federation.None

    /** What [a]'s network offers, from its manifest's features. */
    override fun capabilities(a: Account?): Capabilities {
        val m = a?.let { manifest(it.host) ?: runCatching { of(it) }.getOrNull() }
        return Capabilities(
            reposts = false, threads = true, connections = true,
            edits = m?.has("edit") == true, maxImages = if (m != null && !m.has("media")) 0 else null,
        )
    }

    private val manifests = SafeMap<String, NetManifest>()

    /** Your token per private-network host, sent with image requests there (their media may need signing in). */
    @kotlin.concurrent.Volatile var tokens: Map<String, String> = emptyMap()

    init { privateNetworkName = { host -> manifest(host)?.name } }

    fun useAccounts(accounts: List<Account>) {
        tokens = accounts.filter { it.network == Network.Private }.associate { it.host to it.token }
        // Names for headers and labels before any request has been made.
        accounts.filter { it.network == Network.Private && manifest(it.host) == null }.forEach { a -> a.extra?.let { runCatching { remember(a.host, parse(it)) } } }
    }


    fun parse(text: String): NetManifest = json.decodeFromString(NetManifest.serializer(), text)

    fun remember(host: String, m: NetManifest) { manifests[host] = m }
    fun manifest(host: String): NetManifest? = manifests[host]
    fun of(a: Account): NetManifest = manifest(a.host) ?: parse(a.extra ?: error("No description for ${a.host}.")).also { remember(a.host, it) }

    /** Reads `/.well-known/marumaru.json` from [input]: a domain, a URL or an invite link. */
    suspend fun discover(input: String): Pair<String, NetManifest> {
        val host = hostOf(input)
        val res = request(Req("https://$host/.well-known/marumaru.json"))
        if (!res.ok) error("$host isn't set up for Hiroba.")
        val body = res.body
        return host to parse(body).also { remember(host, it) }
    }

    fun hostOf(input: String) = input.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?').lowercase()

    /** The invite code in a link like `https://friends.example/join?code=ABC` or `…/invite/ABC`. */
    fun inviteIn(input: String): String? =
        inviteParam.find(input)?.groupValues?.get(1)
            ?: invitePath.find(input)?.groupValues?.get(1)

    fun base(m: NetManifest, host: String) = m.api.ifBlank { "/marumaru/v1" }.let { if (it.startsWith("/")) "https://$host$it" else it }.trimEnd('/')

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
                val u = x["url"].str ?: return@mapNotNull null
                // A picture file is a picture, whatever the type says.
                val picture = Regex("""\.(jpe?g|png|webp|gif|heic|avif)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u)
                Media(absolute(u, host), x["thumb"].str?.let { absolute(it, host) }, x["width"].float?.let { w -> x["height"].float?.takeIf { it > 0 }?.let { w / it } },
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

    private fun absolute(u: String, host: String) = if (u.startsWith("/")) "https://$host$u" else u

    /** `{items, next}` pages; [path] gets the cursor appended. */
    suspend fun page(a: Account, path: String, cursor: String?): Page {
        val r = Req(url(a, path + (if ('?' in path) "&" else "?") + "limit=30" + (cursor?.let { "&cursor=" + enc(it) } ?: ""))).fetch(a.token)
        return Page(r["items"].list.map { post(a.host, a.key, it) }, r["next"].str?.takeIf { it.isNotBlank() && it != cursor })
    }

    /** Posts by people you follow there (and your own): goes into Following. */
    suspend fun feed(a: Account, cursor: String?) = page(a, "/feed", cursor)

    /** Every post on the network, newest first: the network's own Home tab. */
    suspend fun everything(a: Account, cursor: String?) = page(a, "/posts", cursor)

    private suspend fun threadOf(a: Account, p: Post): Thread {
        val r = Req(url(a, "/posts/${enc(p.nativeId)}/thread")).fetch(a.token)
        val focus = r["post"]?.let { post(a.host, a.key, it) } ?: p
        // Replies come flat, each naming what it answers; depth follows those links.
        val replies = r["replies"].list.map { post(a.host, a.key, it) }
        val depth = HashMap<String, Int>().apply { put(focus.nativeId, 0) }
        val ordered = mutableListOf<Pair<Post, Int>>()
        fun walk(parent: String, d: Int) {
            replies.filter { it.threadId == parent }.sortedBy { it.createdAt }.forEach { c -> depth[c.nativeId] = d; ordered += c to d; walk(c.nativeId, d + 1) }
        }
        walk(focus.nativeId, 1)
        ordered += replies.filter { it.nativeId !in depth }.map { it to 1 }
        return Thread(r["ancestors"].list.map { post(a.host, a.key, it) }, focus, ordered)
    }

    private suspend fun profileOf(a: Account, id: String): Profile =
        Profile(person(a.host, a.key, Req(url(a, "/people/${enc(id)}")).fetch(a.token)), page(a, "/people/${enc(id)}/posts", null).posts)

    /** Newest first; with [before], only older ones (paging back). */
    override suspend fun notifications(a: Account, older: Notice?): List<Notice> {
        if (!of(a).has("notifications")) return emptyList()
        val before = older?.at
        return Req(url(a, "/notifications?limit=30" + (before?.let { "&before=${enc(it.toString())}" } ?: ""))).fetch(a.token)["items"].list.map { e ->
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
    suspend fun me(a: Account): Person = person(a.host, a.key, Req(url(a, "/me")).fetch(a.token))

    /** Your default audience for new posts there, if the network has audiences. */
    suspend fun defaultAudience(a: Account): String? = of(a).audiences.takeIf { it.isNotEmpty() }?.let { list ->
        Req(url(a, "/me")).fetch(a.token)["audience"].str?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
    }

    internal suspend fun updateProfile(a: Account, name: String, bio: String) {
        Req(url(a, "/me")).method("PATCH", jsonBody(buildJsonObject { put("name", name); put("bio", bio) })).fetch(a.token)
    }

    internal suspend fun uploadAvatar(a: Account, jpeg: ByteArray) {
        Req(url(a, "/me/avatar")).post(Body.Multipart(emptyList(), listOf(FilePart("file", "avatar.jpg", Upload("image/jpeg", jpeg))))).fetch(a.token)
    }

    // ---------- writing ----------

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? {
        val media = d.images.map { upload(a, it.bytes, "image/jpeg", it.alt.ifBlank { null }) }
        val r = Req(url(a, "/posts")).post(jsonBody(buildJsonObject {
            put("text", d.text)
            d.replyTo?.let { put("replyTo", it.nativeId) }
            d.cw?.takeIf { it.isNotBlank() }?.let { put("cw", it) }
            if (d.replyTo == null) d.audiences[a.key]?.let { put("audience", it) }
            if (media.isNotEmpty()) putJsonArray("media") { media.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        })).fetch(a.token)
        return Social.posted(a, r["id"].str, d)
    }

    /** Uploads a picture or video; returns its id for [publish]. */
    internal suspend fun upload(a: Account, bytes: ByteArray, mime: String, alt: String?): String {
        if (!of(a).has("media")) error("${of(a).name} doesn't take pictures.")
        val r = Req(url(a, "/media")).post(Body.Multipart(listOfNotNull(alt?.let { "alt" to it }), listOf(FilePart("file", "upload", Upload(mime, bytes))))).fetch(a.token)
        return r["id"].str ?: error("Upload failed.")
    }

    override suspend fun delete(a: Account, p: Post) { Req(url(a, "/posts/${enc(p.nativeId)}")).delete().fetch(a.token) }

    /** Changes your post's text (needs the network's "edit" feature). */
    override suspend fun edit(a: Account, p: Post, d: Draft) {
        if (!of(a).has("edit")) error("${of(a).name} doesn't let you edit posts.")
        val cw = d.cw?.takeIf { it.isNotBlank() }
        Req(url(a, "/posts/${enc(p.nativeId)}")).method("PATCH", jsonBody(buildJsonObject { put("text", d.text); cw?.let { put("cw", it) } })).fetch(a.token)
    }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post {
        val u = url(a, "/posts/${enc(p.nativeId)}/like")
        if (on) Req(u).post(jsonBody(JsonObject(emptyMap()))).fetch(a.token) else Req(u).delete().fetch(a.token)
        return p.copy(liked = on)
    }

    /** Who [personId] follows, or who follows them: `{items: [Person], next}`. */
    override suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> {
        val me = on(a, ref.host)
        val r = Req(url(me, "/people/${enc(ref.id)}/${if (following) "following" else "followers"}?limit=50" + (cursor?.let { "&cursor=${enc(it)}" } ?: ""))).fetch(me.token)
        return r["items"].list.map { person(me.host, me.key, it) } to r["next"].str?.takeIf { it.isNotBlank() && it != cursor }
    }

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person {
        val u = url(a, "/people/${enc(person.id)}/follow")
        if (on) Req(u).post(jsonBody(JsonObject(emptyMap()))).fetch(a.token) else Req(u).delete().fetch(a.token)
        return person.copy(isFollowing = on)
    }

    /** Takes [reply] off your post (comment rules), where the server allows it. */
    override suspend fun removeReply(a: Account, root: Post, reply: Post): Boolean {
        if (!of(a).has("remove-replies")) return false
        Req(url(a, "/posts/${enc(reply.nativeId)}")).delete().fetch(a.token)
        return true
    }

    /** A private network is read only through your account on it. */
    private fun on(a: Account?, host: String) = a?.takeIf { it.network == Network.Private && it.host == host } ?: error("Sign in to $host to see this.")

    override suspend fun thread(p: Post, a: Account?) = threadOf(on(a, p.host), p)
    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?) = emptyList<Pair<Post, Int>>() to null
    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean) = profileOf(on(a, ref.host), ref.id)
    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?) = Page(emptyList(), null)

    /** Private posts never leave their network: no lookups from elsewhere. */
    override suspend fun resolvePost(a: Account, p: Post) = if (p.host == a.host) p.nativeId else error("${a.host} couldn't find this post.")
    override suspend fun findPerson(host: String, handle: String, via: String?) = error("Open private profiles from their posts.")
    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = error("${p.sourceName} doesn't have reposts.")

    override suspend fun home(a: Account, cursor: String?) = feed(a, cursor)
    override suspend fun popular(host: String, a: Account?, cursor: String?) = Page(emptyList(), null)
    override suspend fun local(host: String, a: Account?, cursor: String?) = Page(emptyList(), null)
    override suspend fun feeds(a: Account) = listOf(Feeds.privateNetworkTab(a))
    override suspend fun feed(f: FeedSource, a: Account, cursor: String?) = if (f.kind == "network") everything(a, cursor) else feed(a, cursor)
    override suspend fun ownId(a: Account) = me(a).id
    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?) = Page(emptyList(), null)
    override suspend fun searchPeople(host: String, a: Account?, q: String) = emptyList<Person>()

    // ---------- accounts ----------

    /** Signs in, or with [invite] non-null signs up; returns the account. */
    suspend fun authenticate(host: String, m: NetManifest, username: String, password: String, signUp: Boolean, invite: String?): Account {
        val body = buildJsonObject {
            put("username", username.removePrefix("@").trim()); put("password", password)
            if (signUp) invite?.takeIf { it.isNotBlank() }?.let { put("invite", it.trim()) }
        }
        val res = request(Req(base(m, host) + if (signUp) "/signup" else "/login").post(jsonBody(body)))
        val r = runCatching { json.parseToJsonElement(res.body) }.getOrNull()
        if (!res.ok) throw HttpError(res.code, res.body, r["error"].str ?: r["message"].str ?: "HTTP ${res.code}")
        val token = r["token"].str ?: error("${m.name} didn't send back a sign-in token.")
        val me = r["user"]?.let { person(host, "", it) }
        return Account(Network.Private, host, me?.handle ?: "@${username.removePrefix("@")}", token, extra = json.encodeToString(NetManifest.serializer(), m))
    }
}

/** Your name, bio and picture on a private network (no banners). */
object PrivateAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) = PrivateNet.updateProfile(a, name, bio)

    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        if (banner != null) error("${PrivateNet.of(a).name} doesn't have banners.")
        avatar?.let { PrivateNet.uploadAvatar(a, it) }
    }
}

// Compiled once, not on every call.
private val inviteParam = Regex("""[?&](?:code|invite)=([^&#\s]+)""")
private val invitePath = Regex("""/(?:join|invite)/([^/?#\s]+)""")

package app.marumaru

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * PeerTube: videos in channels, with comment threads. People you browse are channels (name@host); your own profile
 * is an account. Sepia Search indexes every PeerTube server, so Discover and tags reach them all.
 */
object PeerTubeClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val moderation get() = PeerTubeModeration
    override val account get() = PeerTubeAccount
    override val signIn get() = PeerTubeSignIn
    override val directory get() = PeerTubeDirectory
    override val federation get() = Federation.ActivityPub
    override val renews get() = true

    private val caps = Capabilities(reposts = false, connections = false, search = true, needsVideo = true, needsTitle = true, banner = false)
    override fun capabilities(a: Account?) = caps

    private const val SEPIA = "https://sepiasearch.org/api/v1/search/videos"

    /** Video lists: offset via start. */
    internal suspend fun page(host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val list = Req(Paged.join("https://$host/api/v1/$path", "start=$start&count=20")).fetch(token)["data"].list
        return Page(list.map { peertubePost(host, it, via) }, if (list.isEmpty()) null else (start + list.size).toString())
    }

    /** Videos from Sepia Search point at their own server. */
    private fun fromAnywhere(list: List<JsonElement>, fallback: String, a: Account?) =
        list.map { v -> (v["account"]["host"].str ?: fallback).let { vh -> peertubePost(vh, v, a?.key.takeIf { vh == a?.host }) } }

    private val Post.isComment get() = id.startsWith("tube-c:")

    override suspend fun resolvePost(a: Account, p: Post) = p.nativeId

    override suspend fun findPerson(host: String, handle: String, via: String?) =
        handle.removePrefix("@").let { h -> ProfileRef(Network.PeerTube, host, if ('@' in h) h else "$h@$host", via) }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/videos/${p.nativeId}/rate").method("PUT", """{"rating":"${if (on) "like" else "none"}"}""".toBody(JSON_TYPE)).fetch(t)
        p.copy(liked = on)
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post = error("${p.sourceName} doesn't have reposts.")

    /** Following a channel is a subscription. */
    override suspend fun follow(a: Account, person: Person, on: Boolean): Person = Session.withToken(a) { t ->
        if (on) Req("https://${a.host}/api/v1/users/me/subscriptions").post(jsonBody(buildJsonObject { put("uri", person.id) })).fetch(t)
        else Req("https://${a.host}/api/v1/users/me/subscriptions/${enc(person.id)}").delete().fetch(t)
        person.copy(isFollowing = on)
    }

    // ---------- feeds ----------

    override suspend fun home(a: Account, cursor: String?) = Session.withToken(a) { t -> page(a.host, "users/me/subscriptions/videos?sort=-publishedAt", t, a.key, cursor) }

    override suspend fun popular(host: String, a: Account?, cursor: String?) = page(host, "videos?sort=-trending", null, a?.key, cursor)

    override suspend fun local(host: String, a: Account?, cursor: String?) = page(host, "videos?isLocal=true&sort=-publishedAt", null, null, cursor)

    /** Every PeerTube server through Sepia Search; your own (or the browse server) when Sepia doesn't answer. */
    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val q = query("tagsOneOf" to tag, "count" to "30", "sort" to "-publishedAt", "start" to start.toString())
        val h = a?.host ?: Browse.host(Network.PeerTube)
        val list = runCatching { Req("$SEPIA?$q").fetch()["data"].list }.getOrNull()?.takeIf { it.isNotEmpty() || start > 0 }
            ?: Req("https://$h/api/v1/search/videos?$q").fetch()["data"].list
        return Page(fromAnywhere(list, h, null), if (list.isEmpty()) null else (start + list.size).toString())
    }

    override suspend fun feeds(a: Account): List<FeedSource> = Session.withToken(a) { t ->
        fun src(kind: String, param: String, title: String, subtitle: String) = FeedSource(a.key, Network.PeerTube, kind, param, title, subtitle)
        buildList {
            add(src("local", "", "Local videos", "Uploaded to ${a.host}"))
            add(src("trending", "", "Trending", "On ${a.host}"))
            add(src("recent", "", "Recently added", "Everything ${a.host} knows about"))
            Req("https://${a.host}/api/v1/users/me/subscriptions?count=50").fetch(t)["data"].list.forEach {
                add(src("channel", "${it["name"].str}@${it["host"].str}", it["displayName"].str.orEmpty(), "Channel you follow"))
            }
        }
    }

    override suspend fun feed(f: FeedSource, a: Account, cursor: String?) = page(
        a.host,
        when (f.kind) {
            "local" -> "videos?isLocal=true&sort=-publishedAt"
            "trending" -> "videos?sort=-trending"
            "recent" -> "videos?sort=-publishedAt"
            else -> "video-channels/${enc(f.param)}/videos?sort=-publishedAt"
        },
        null, a.key, cursor,
    )

    /** [a]'s ten newest uploads. */
    suspend fun ownVideos(a: Account): List<Post> = Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/users/me/videos?count=10&sort=-publishedAt").fetch(t)["data"].list.map { peertubePost(a.host, it, a.key) }
    }

    override suspend fun ownId(a: Account) = a.handle.removePrefix("@")

    /** Videos point at their watch page; the server gives the HLS playlist or the best MP4. */
    override suspend fun playable(p: Post, m: Media): String {
        val v = Req("https://${p.host}/api/v1/videos/${p.nativeId}").fetch()
        return v["streamingPlaylists"][0]["playlistUrl"].str
            ?: v["files"].list.maxByOrNull { it["resolution"]["id"].int ?: 0 }?.get("fileUrl").str
            ?: error("This video has no playable stream.")
    }

    // ---------- your videos and comments ----------

    override suspend fun delete(a: Account, p: Post) {
        Session.withToken(a) { t ->
            Req(if (p.isComment) "https://${a.host}/api/v1/videos/${p.threadId}/comments/${p.nativeId}" else "https://${a.host}/api/v1/videos/${p.nativeId}").delete().fetch(t)
        }
    }

    /** Comments on your own video can be deleted. */
    override suspend fun removeReply(a: Account, root: Post, reply: Post): Boolean = reply.isComment && Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/videos/${reply.threadId}/comments/${reply.nativeId}").delete().fetch(t)
        true
    }

    // ---------- threads and people ----------

    override suspend fun thread(p: Post, a: Account?) = moreReplies(p, a, null).let { (down, next) -> Thread(emptyList(), p, down, next) }

    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val start = cursor?.toIntOrNull() ?: 0
        val list = Req("https://${p.host}/api/v1/videos/${p.nativeId}/comment-threads?count=30&start=$start&sort=-createdAt").fetch()["data"].list
        return list.filterNot { it["isDeleted"].bool }.map { peertubeComment(it, p.host, p.via) to 1 } to if (list.isEmpty()) null else (start + list.size).toString()
    }

    /** Channels and accounts share a shape; the channel and its videos are asked for together, the account only when it isn't one. */
    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile = coroutineScope {
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        val base = "https://${ref.host}/api/v1"
        val channel = async(Dispatchers.IO) { runCatching { Req("$base/video-channels/${enc(ref.id)}").fetch() } }
        val channelVideos = async(Dispatchers.IO) { runCatching { Req("$base/video-channels/${enc(ref.id)}/videos?count=20&sort=-publishedAt").fetch() } }
        val found = channel.await().getOrElse { e -> if (e !is HttpError || e.code != 404) throw e; null }
        val (who, videos) = if (found != null) found to channelVideos.await().getOrThrow() else {
            val h = "$base/accounts/${enc(ref.id)}"
            val p = async(Dispatchers.IO) { Req(h).fetch() }
            val v = async(Dispatchers.IO) { Req("$h/videos?count=20&sort=-publishedAt").fetch() }
            p.await() to v.await()
        }
        val posts = videos["data"].list.map { peertubePost(ref.host, it, via) }
        Profile(peertubeChannel(who, ref.host, via), posts, if (posts.isEmpty()) null else "${if (found != null) "channel" else "account"}:${posts.size}")
    }

    /** The cursor is "channel:<offset>" or "account:<offset>": a profile is a channel unless it turned out to be an account. */
    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page {
        val via = ref.via ?: a?.key.takeIf { a?.host == ref.host }
        val kind = cursor?.substringBefore(':') ?: "channel"
        val start = cursor?.substringAfter(':')?.toIntOrNull() ?: 0
        val path = "${if (kind == "account") "accounts" else "video-channels"}/${enc(ref.id)}/videos?count=20&sort=-publishedAt&start=$start"
        val list = try {
            Req("https://${ref.host}/api/v1/$path").fetch()["data"].list
        } catch (e: HttpError) {
            if (cursor == null && e.code == 404) return profilePosts(ref, a, "account:0") else throw e
        }
        return Page(list.map { peertubePost(ref.host, it, via) }, if (list.isEmpty()) null else "$kind:${start + list.size}")
    }

    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val list = Req("https://$host/api/v1/search/videos?${query("search" to q, "count" to "20", "start" to "$start")}").fetch()["data"].list
        return Page(list.map { peertubePost(host, it, a?.key) }, if (list.isEmpty()) null else (start + list.size).toString())
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String) =
        Req("https://$host/api/v1/search/video-channels?${query("search" to q, "count" to "10")}").fetch()["data"].list.map { peertubeChannel(it, host, a?.key) }

    /** Newest page only: PeerTube pages notifications by offset, not by the oldest one shown. */
    override suspend fun notifications(a: Account, older: Notice?): List<Notice> = if (older != null) emptyList() else Session.withToken(a) { t ->
        Req("https://${a.host}/api/v1/users/me/notifications?count=20&sort=-createdAt").fetch(t)["data"].list.map { n ->
            val comment = n["comment"]
            val follow = n["actorFollow"]
            val video = n["video"]
            val (kind, who, text) = when {
                comment != null -> Triple(NoticeKind.Reply, comment["account"], "Commented on ${comment["video"]["name"].str.orEmpty()}")
                follow != null -> Triple(NoticeKind.Follow, follow["follower"], "")
                else -> Triple(NoticeKind.Other, video?.get("channel"), "New video: ${video["name"].str.orEmpty()}")
            }
            Notice(
                "${a.key}:${n["id"].str}", Network.PeerTube, kind,
                who?.let { Person(Network.PeerTube, "${it["name"].str}@${it["host"].str}", it["displayName"].str ?: it["name"].str.orEmpty(), "@${it["name"].str}@${it["host"].str}", null, a.host) },
                text, time(n["createdAt"].str),
            )
        }
    }

    // ---------- publishing ----------

    /** A reply is a comment (on the video, or under a comment); otherwise the video is uploaded to your first channel. */
    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        val parent = d.replyTo
        if (parent != null) {
            val url = if (parent.isComment) "$h/api/v1/videos/${parent.threadId}/comments/${parent.nativeId}" else "$h/api/v1/videos/${parent.nativeId}/comment-threads"
            Req(url).post(jsonBody(buildJsonObject { put("text", d.text) })).fetch(t)
        } else {
            val v = d.video!!
            val channel = Req("$h/api/v1/users/me").fetch(t)["videoChannels"][0]["id"].str ?: error("Create a channel on ${a.host} first.")
            val fields = listOfNotNull("channelId" to channel, "name" to d.title!!.trim(), "privacy" to "1", d.text.takeIf { it.isNotBlank() }?.let { "description" to it },
                d.lang?.let { "language" to it }, d.cw?.takeIf { it.isNotBlank() }?.let { "nsfw" to "true" })
            Req("$h/api/v1/videos/upload").post(Body.Multipart(fields, listOf(FilePart("videofile", v.name, v.body)))).fetch(t)
        }
        null
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) = error("PeerTube posts can't be edited from here")

    override suspend fun renew(a: Account): Account {
        val (id, secret) = a.extra?.split('\n')?.takeIf { it.size == 2 } ?: error("Sign in to PeerTube again.")
        val t = Req("https://${a.host}/api/v1/users/token").post(Body.Form(listOf(
            "client_id" to id, "client_secret" to secret, "grant_type" to "refresh_token", "refresh_token" to a.refresh.orEmpty(),
        ))).fetch()
        return a.copy(token = t["access_token"].str ?: error("Sign in to PeerTube again."), refresh = t["refresh_token"].str ?: a.refresh)
    }

    // ---------- Discover ----------

    override val showcaseTitle get() = "Channels"

    private fun channel(ch: JsonElement, h: String) = Showcase(
        Network.PeerTube, "channel", "${ch["name"].str}@${ch["host"].str}", h, ch["displayName"].str.orEmpty(), "@${ch["name"].str}@${ch["host"].str}",
        ch["avatars"].list.firstOrNull()?.let { it["fileUrl"].str ?: ("https://$h" + it["path"].str) },
    )

    /** Your server's trending videos first; Sepia Search (the most watched of the last few days everywhere) takes over when it answers. */
    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val a = b.account
        val h = a?.host ?: Browse.host(Network.PeerTube)
        val local = b.soon(emptyList()) { Req("https://$h/api/v1/videos?sort=-trending&count=25").fetch()["data"].list }
        val since = (kotlin.time.Clock.System.now() - kotlin.time.Duration.parse("4d")).toString()
        val wide = b.soon(emptyList()) { Req("$SEPIA?" + query("count" to "30", "sort" to "-views", "startDate" to since, "nsfw" to "false")).fetch()["data"].list }
        return {
            val raw = wide.get().ifEmpty { local.get() }
            // Channels behind today's trending videos, which beats PeerTube's unsorted channel list.
            val channels = raw.mapNotNull { it["channel"] }.distinctBy { "${it["name"].str}@${it["host"].str}" }.take(12).map { channel(it, h) }
            DiscoverPage(showcases = channels, posts = fromAnywhere(raw, h, a), next = raw.size.takeIf { it > 0 }?.toString())
        }
    }

    override suspend fun searchShowcases(host: String, a: Account?, q: String) =
        Req("https://$host/api/v1/search/video-channels?${query("search" to q, "count" to "15")}").fetch()["data"].list.map { channel(it, host) }

    /** A channel's videos from its own server (the server that listed it may not carry it). */
    override suspend fun showcasePosts(s: Showcase, a: Account?, cursor: String?): Page {
        val home = s.param.substringAfter('@', s.host)
        return page(home, "video-channels/${enc(s.param)}/videos?sort=-publishedAt", null, a?.key.takeIf { a?.host == home }, cursor)
    }

    override suspend fun pinnable(s: Showcase, a: Account) = FeedSource(a.key, s.network, "channel", s.param, s.title, s.subtitle)
}

/** Abuse reports, account and server block lists (PeerTube has no mutes; muting blocks). */
object PeerTubeModeration : ModerationPart {
    override val canBlockServer get() = true

    /** People in this app are channels; blocks and reports apply to the account that owns one. */
    private suspend fun owner(a: Account, x: Target): JsonElement {
        val base = "https://${a.host}/api/v1"
        return runCatching { Req("$base/video-channels/${enc(x.fullHandle)}").fetch()["ownerAccount"] }.getOrNull()
            ?: Req("$base/accounts/${enc(x.fullHandle)}").fetch()
    }

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        val p = x.post
        val account = if (p == null) owner(a, x)["id"].int else null
        Session.withToken(a) { t ->
            Req("https://${a.host}/api/v1/abuses").post(jsonBody(buildJsonObject {
                put("reason", text.padEnd(2, '.'))
                putJsonArray("predefinedReasons") { add(JsonPrimitive(reason.peertube)) }
                when {
                    p == null -> putJsonObject("account") { put("id", account) }
                    p.id.startsWith("tube-c:") -> putJsonObject("comment") { put("id", p.nativeId.toInt()) }
                    else -> putJsonObject("video") { put("id", p.nativeId) }
                }
            })).fetch(t)
        }
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) {
        val acct = owner(a, x).let { "${it["name"].str}@${it["host"].str}" }
        Session.withToken(a) { t ->
            if (on) Req("https://${a.host}/api/v1/users/me/blocklist/accounts").post(jsonBody(buildJsonObject { put("accountName", acct) })).fetch(t)
            else Req("https://${a.host}/api/v1/users/me/blocklist/accounts/${enc(acct)}").delete().fetch(t)
        }
    }

    override suspend fun mute(a: Account, x: Target, on: Boolean) = block(a, x, on)

    override suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        Session.withToken(a) { t ->
            if (on) Req("https://${a.host}/api/v1/users/me/blocklist/servers").post(jsonBody(buildJsonObject { put("host", domain) })).fetch(t)
            else Req("https://${a.host}/api/v1/users/me/blocklist/servers/${enc(domain)}").delete().fetch(t)
        }
    }

    override suspend fun blocks(a: Account): List<BlockEntry> = Session.withToken(a) { t ->
        val h = "https://${a.host}"
        Req("$h/api/v1/users/me/blocklist/accounts?count=100").fetch(t)["data"].list.map { b ->
            val acc = b["blockedAccount"]
            val name = "${acc["name"].str}@${acc["host"].str}"
            BlockEntry(BlockKind.Blocked, acc["displayName"].str ?: name, "@$name") { Req("$h/api/v1/users/me/blocklist/accounts/${enc(name)}").delete().fetch(t) }
        } + Req("$h/api/v1/users/me/blocklist/servers?count=100").fetch(t)["data"].list.mapNotNull { it["blockedServer"]["host"].str }.map { d ->
            BlockEntry(BlockKind.Server, d, "") { Req("$h/api/v1/users/me/blocklist/servers/${enc(d)}").delete().fetch(t) }
        }
    }

    override suspend fun synced(a: Account): AccountBlocks = Session.withToken(a) { t ->
        suspend fun all(path: String): List<JsonElement> {
            val out = mutableListOf<JsonElement>()
            repeat(AccountSync.PAGES) { i ->
                val page = Req("https://${a.host}/api/v1/users/me/blocklist/$path?count=100&start=${i * 100}").fetch(t)["data"].list
                out += page
                if (page.size < 100) return out
            }
            return out
        }
        val people = all("accounts").mapTo(HashSet()) { "${it["blockedAccount"]["name"].str}@${it["blockedAccount"]["host"].str}".lowercase() }
        val servers = all("servers").mapNotNullTo(HashSet()) { it["blockedServer"]["host"].str?.lowercase() }
        AccountBlocks(people = people, servers = servers)
    }
}

object PeerTubeAccount : AccountPart {
    override suspend fun updateProfile(a: Account, name: String, bio: String) {
        Session.withToken(a) { t -> Req("https://${a.host}/api/v1/users/me").method("PUT", jsonBody(buildJsonObject { put("displayName", name); put("description", bio) })).fetch(t) }
    }

    /** PeerTube accounts have no banner. */
    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        avatar ?: return
        Session.withToken(a) { t ->
            Req("https://${a.host}/api/v1/users/me/avatar/pick").post(Body.Multipart(emptyList(), listOf(FilePart("avatarfile", "avatar.jpg", Upload("image/jpeg", avatar))))).fetch(t)
        }
    }
}

/** The server's own OAuth client, with your password; sign-up runs inside MaruMaru. */
object PeerTubeSignIn : SignInPart {
    override suspend fun signIn(host: String, user: String, password: String, code: String?): Account {
        val client = Req("https://$host/api/v1/oauth-clients/local").fetch()
        val id = client["client_id"].str ?: error("$host doesn't allow app sign-in.")
        val secret = client["client_secret"].str.orEmpty()
        val t = Req("https://$host/api/v1/users/token").post(Body.Form(listOf(
            "client_id" to id, "client_secret" to secret, "grant_type" to "password", "username" to user.trim(), "password" to password,
        ))).fetch()
        val token = t["access_token"].str ?: error("$host didn't sign you in.")
        val me = Req("https://$host/api/v1/users/me").fetch(token)
        return Account(Network.PeerTube, host, "@${me["username"].str}@$host", token, t["refresh_token"].str, "$id\n$secret")
    }
}

/** joinpeertube.org's server list. */
object PeerTubeDirectory : DirectoryPart {
    override val software = setOf("peertube")
    override fun defaultServer(lang: String) = if (lang == "fr") "framatube.org" else "tilvids.com"

    override suspend fun servers() = Req("https://instances.joinpeertube.org/api/v1/instances?start=0&count=150&sort=-totalUsers&healthy=true").fetch()["data"].list.map {
        ServerInfo(Network.PeerTube, it["host"].str.orEmpty(), it["name"].str ?: it["host"].str.orEmpty(), it["shortDescription"].str.orEmpty(), it["totalUsers"].int,
            it["signupAllowed"].bool, it["signupRequiresApproval"].bool, it["banners"][0]["url"].str, it["languages"].list.mapNotNull { l -> l.str })
    }

    override suspend fun details(host: String): ServerDetails {
        val h = "https://$host"
        val about = Req("$h/api/v1/config/about").fetch()["instance"]
        val config = Req("$h/api/v1/config").fetch()
        val users = runCatching { Req("$h/api/v1/server/stats").fetch()["totalUsers"].int }.getOrNull()
        return ServerDetails(
            ServerInfo(Network.PeerTube, host, about["name"].str ?: host, about["shortDescription"].str.orEmpty(), users,
                config["signup"]["allowed"].bool, config["signup"]["requiresApproval"].bool),
            about = about["description"].str ?: about["shortDescription"].str.orEmpty(), aboutFormat = TextFormat.Markdown,
            rules = listOfNotNull(about["terms"].str?.let { plainMarkdown(it) }?.ifBlank { null }),
            admin = about["maintenanceLifetime"].str, contact = null, version = config["serverVersion"].str,
            emailRequired = config["signup"]["requiresEmailVerification"].bool,
        )
    }

    override fun signUpPage(host: String) = "https://$host/signup"
    override val nativeSignUp get() = true

    suspend fun signUp(host: String, user: String, password: String, email: String, reason: String): SignUpResult {
        val signup = Req("https://$host/api/v1/config").fetch()["signup"]
        val body = jsonBody(buildJsonObject {
            put("username", user.trim()); put("password", password); put("email", email.trim()); put("displayName", user.trim())
            if (signup["requiresApproval"].bool) put("registrationReason", reason.ifBlank { "Joining to watch and comment." })
        })
        if (signup["requiresApproval"].bool) {
            Req("https://$host/api/v1/users/registrations/request").post(body).fetch()
            return SignUpResult.Pending("$host will review your request. Sign in once it's approved.")
        }
        Req("https://$host/api/v1/users/register").post(body).fetch()
        if (signup["requiresEmailVerification"].bool) return SignUpResult.Pending("Check your email to confirm the account, then sign in.")
        return SignUpResult.SignedIn(PeerTubeSignIn.signIn(host, user, password, null))
    }
}

package app.marumaru.features

import app.marumaru.i18n.uiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.net.HttpError
import app.marumaru.net.hostRetryDelay
import app.marumaru.net.Job
import app.marumaru.net.Page
import app.marumaru.net.job
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.private.PrivateNet
import app.marumaru.text.compact
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Network-specific feeds beyond the home timeline, plus a few per-account lookups. Blocking; run on Dispatchers.IO. */
object Feeds {

    /** Every extra feed [a] can pin: built-in timelines first, then the account's own lists, feeds, antennas, communities, channels. */
    fun available(a: Account, renewed: Renewed): List<FeedSource> {
        fun src(kind: String, param: String, title: String, subtitle: String = "") = FeedSource(a.key, a.network, kind, param, title, subtitle)
        val h = "https://${a.host}"
        return when (a.network) {
            Network.Bluesky -> Sources.authed(a, renewed) { t ->
                val prefs = get("$h/xrpc/app.bsky.actor.getPreferences", t)["preferences"].list
                val saved = prefs.firstOrNull { it["\$type"].str == "app.bsky.actor.defs#savedFeedsPrefV2" }["items"].list
                val feedUris = saved.filter { it["type"].str == "feed" }.mapNotNull { it["value"].str }
                val listUris = saved.filter { it["type"].str == "list" }.mapNotNull { it["value"].str }
                val feeds = if (feedUris.isEmpty()) emptyList() else
                    get("$h/xrpc/app.bsky.feed.getFeedGenerators?" + feedUris.joinToString("&") { "feeds=${enc(it)}" }, t)["feeds"].list
                        .map { src("feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(), "Saved feed by @${it["creator"]["handle"].str}") }
                val lists = listUris.mapNotNull { uri ->
                    runCatching { get("$h/xrpc/app.bsky.graph.getList?${query("list" to uri, "limit" to "1")}", t)["list"]["name"].str }.getOrNull()
                        ?.let { src("list", uri, it, "Your list") }
                }
                val popular = get("$h/xrpc/app.bsky.unspecced.getPopularFeedGenerators?limit=15", t)["feeds"].list
                    .map { src("feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(), "Popular feed by @${it["creator"]["handle"].str}") }
                (feeds + lists + popular).distinctBy { it.key }
            }
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> buildList {
                add(src("local", "", "Local", "Everyone on ${a.host}"))
                add(src("federated", "", "Federated", "Everyone ${a.host} knows about"))
                if (a.network == Network.Mastodon || a.network == Network.Friendica) {
                    get("$h/api/v1/lists", a.token).list.forEach { add(src("list", it["id"].str.orEmpty(), it["title"].str.orEmpty(), "Your list")) }
                    get("$h/api/v1/followed_tags?limit=40", a.token).list.forEach { add(src("tag", it["name"].str.orEmpty(), "#${it["name"].str}", "Followed tag")) }
                }
            }
            Network.Misskey -> buildList {
                add(src("local", "", "Local", "Everyone on ${a.host}"))
                add(src("social", "", "Social", "Home plus local"))
                add(src("global", "", "Global", "Everyone ${a.host} knows about"))
                val i = buildJsonObject { put("i", a.token); put("limit", 50) }
                post("$h/api/antennas/list", buildJsonObject { put("i", a.token) }).list.forEach { add(src("antenna", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Antenna")) }
                post("$h/api/users/lists/list", buildJsonObject { put("i", a.token) }).list.forEach { add(src("list", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Your list")) }
                post("$h/api/channels/followed", i).list.forEach { add(src("channel", it["id"].str.orEmpty(), it["name"].str.orEmpty(), "Channel")) }
            }
            Network.Lemmy -> buildList {
                add(src("local", "", "Local", "Communities on ${a.host}"))
                add(src("all", "", "All", "Every community ${a.host} knows about"))
                get("$h/api/v3/community/list?type_=Subscribed&limit=50", a.token)["communities"].list.forEach {
                    val c = it["community"]
                    add(src("community", c["id"].str.orEmpty(), c["title"].str ?: c["name"].str.orEmpty(), "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}"))
                }
            }
            Network.PeerTube -> Sources.authed(a, renewed) { t ->
                buildList {
                    add(src("local", "", "Local videos", "Uploaded to ${a.host}"))
                    add(src("trending", "", "Trending", "On ${a.host}"))
                    add(src("recent", "", "Recently added", "Everything ${a.host} knows about"))
                    get("$h/api/v1/users/me/subscriptions?count=50", t)["data"].list.forEach {
                        add(src("channel", "${it["name"].str}@${it["host"].str}", it["displayName"].str.orEmpty(), "Channel you follow"))
                    }
                }
            }
            Network.Loops -> buildList {
                add(src("foryou", "", "For you", "Picked for you on ${a.host}"))
                add(src("local", "", "Local", "Newest on ${a.host}"))
                runCatching { Loops.trendingTags(a.host) }.getOrDefault(emptyList()).forEach { add(src("tag", it.name.removePrefix("#"), it.name, it.detail.orEmpty())) }
            }
            Network.Hubzilla -> emptyList()
            Network.Private -> listOf(FeedSource(a.key, a.network, "network", "", PrivateNet.of(a).name, "Everything on ${PrivateNet.of(a).name}, newest first"))
            Network.Nostr -> listOf(src("global", "", "Global", "Latest notes on public relays"))
        }
    }

    // ---------- one feed for a private network, however many accounts you have there ----------

    private fun hostOf(f: FeedSource, accounts: List<Account>) = accounts.firstOrNull { it.key == f.account }?.host.takeIf { f.network == Network.Private && f.kind == "network" }

    /** Whether [a] and [b] are the same private network's feed, from two of your accounts. */
    fun same(a: FeedSource, b: FeedSource, accounts: List<Account>) = a.key == b.key || hostOf(a, accounts)?.let { it == hostOf(b, accounts) } == true

    /** [pinned] with each private network in it once. */
    fun onePerNetwork(pinned: List<FeedSource>, accounts: List<Account>): List<FeedSource> =
        pinned.fold(emptyList()) { kept, f -> if (kept.any { same(it, f, accounts) }) kept else kept + f }

    /** The accounts whose view of [f] it shows: its own first, then your others on that private network. */
    fun viewers(f: FeedSource, accounts: List<Account>): List<Account> {
        val own = accounts.firstOrNull { it.key == f.account } ?: return emptyList()
        return listOf(own) + if (hostOf(f, accounts) == null) emptyList() else accounts.filter { it.network == Network.Private && it.host == own.host && it.key != own.key }
    }

    /** An aggregate cursor is ordered by viewer. Never share it across viewer sets or by display name. */
    fun pinned(f: FeedSource, accounts: List<Account>, renewed: Renewed): Job? {
        val readers = viewers(f, accounts)
        if (readers.isEmpty()) return null
        val host = readers.map(Sources::feedHost).distinct().singleOrNull()
        val key = json.encodeToString(listOf(f.key) + readers.map { it.key })
        return job(f.title, host, "pinned", "pinned:$key") { cursor ->
            fetchAll(f, readers, renewed, cursor)
        }
    }

    /**
     * A page of [f] as all of [viewers] see it: every post once, from the first of them that can see it, so what only one
     * may see is there too. The cursor holds each one's place; one that fails is asked again with the next page.
     */
    suspend fun fetchAll(f: FeedSource, viewers: List<Account>, renewed: Renewed, cursor: String?, fetch: suspend (FeedSource, Account, String?) -> Page = { s, a, c -> fetch(s, a, renewed, c) }): Page {
        if (viewers.size == 1) return fetch(f, viewers[0], cursor)
        val from: List<String?> = cursor?.let { json.decodeFromString(it) } ?: viewers.map { null }
        val pages = coroutineScope {
            viewers.mapIndexed { i, a -> async { if (from.getOrNull(i) == ENDED) null else runCatching { fetch(f.copy(account = a.key), a, from.getOrNull(i)) }.onFailure { if (it is CancellationException) throw it } } }.awaitAll()
        }
        val got = pages.mapNotNull { it?.getOrNull() }
        val failures = pages.mapNotNull { it?.exceptionOrNull() }
        fun limit(error: Throwable) = maxOf(hostRetryDelay(error), if ((error as? HttpError)?.code == 429) 60_000L else 0L)
        val limited = failures.maxByOrNull(::limit)
        if (got.isEmpty() && limited != null) throw limited
        val next = pages.mapIndexed { i, p -> if (p == null) ENDED else p.fold({ it.next ?: ENDED }, { from.getOrNull(i) }) }
        return Page(got.flatMap { it.posts }.distinctBy { it.id }.sortedByDescending { it.createdAt }, if (next.all { it == ENDED }) null else json.encodeToString(next),
            retryAfterMs = limited?.let(::limit) ?: 0L)
    }

    /** In [fetchAll]'s cursor: that account has no more. */
    private const val ENDED = ""

    /** Bluesky custom feeds matching [q], by popularity. */
    fun searchBluesky(a: Account, q: String): List<FeedSource> =
        get("https://public.api.bsky.app/xrpc/app.bsky.unspecced.getPopularFeedGenerators?${query("query" to q, "limit" to "30")}")["feeds"].list.map {
            FeedSource(a.key, a.network, "feed", it["uri"].str.orEmpty(), it["displayName"].str.orEmpty(),
                listOfNotNull("by @${it["creator"]["handle"].str}", it["likeCount"].int?.let { n -> "${compact(n)} likes" }).joinToString(" · "))
        }

    suspend fun fetch(f: FeedSource, a: Account, renewed: Renewed, cursor: String?): Page {
        val h = a.host
        return when (a.network) {
            Network.Bluesky -> Sources.authed(a, renewed) { t ->
                val path = if (f.kind == "list") "app.bsky.feed.getListFeed?${query("list" to f.param, "limit" to "30")}" else "app.bsky.feed.getFeed?${query("feed" to f.param, "limit" to "30")}"
                Paged.bluesky("https://$h", path, t, a.key, cursor)
            }
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val path = when (f.kind) {
                    "local" -> "timelines/public?local=true&limit=30"
                    "federated" -> "timelines/public?limit=30"
                    "list" -> "timelines/list/${f.param}?limit=30"
                    else -> "timelines/tag/${enc(f.param)}?limit=30"
                }
                Paged.mastodon(a.network, h, "/api/v1/$path", a.token, a.key, cursor)
            }
            Network.Misskey -> {
                val (endpoint, extra) = when (f.kind) {
                    "local" -> "notes/local-timeline" to null
                    "social" -> "notes/hybrid-timeline" to null
                    "global" -> "notes/global-timeline" to null
                    "antenna" -> "antennas/notes" to ("antennaId" to f.param)
                    "list" -> "notes/user-list-timeline" to ("listId" to f.param)
                    else -> "channels/timeline" to ("channelId" to f.param)
                }
                Paged.misskey(h, endpoint, buildJsonObject { put("i", a.token); put("limit", 30); extra?.let { (k, v) -> put(k, v) } }, a.key, cursor)
            }
            Network.Lemmy -> Paged.lemmy(
                h,
                when (f.kind) {
                    "local" -> "type_=Local&sort=Hot"
                    "all" -> "type_=All&sort=Hot"
                    else -> "community_id=${f.param}&sort=Hot"
                },
                a.token, a.key, cursor,
            )
            Network.PeerTube -> Paged.peertube(
                h,
                when (f.kind) {
                    "local" -> "videos?isLocal=true&sort=-publishedAt"
                    "trending" -> "videos?sort=-trending"
                    "recent" -> "videos?sort=-publishedAt"
                    else -> "video-channels/${enc(f.param)}/videos?sort=-publishedAt"
                },
                null, a.key, cursor,
            )
            Network.Loops -> Sources.authed(a, renewed) { t ->
                val me = a.copy(token = t)
                when (f.kind) {
                    "foryou" -> Loops.public(h, me, cursor)
                    "local" -> Loops.local(me, cursor)
                    else -> Loops.tag(h, f.param, me, cursor)
                }
            }
            Network.Hubzilla -> Hubzilla.home(a, cursor)
            Network.Private -> if (f.kind == "network") PrivateNet.everything(a, cursor) else PrivateNet.feed(a, cursor)
            Network.Nostr -> Paged.nostr("""{"kinds":[1],"limit":80}""", a.key, skipBots = true, cursor)
        }
    }

    /** Where [a]'s own profile lives. Older Mastodon/Misskey sign-ins didn't store the account id, so look it up. */
    fun ownProfile(a: Account): ProfileRef {
        val id = when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> a.extra ?: get("https://${a.host}/api/v1/accounts/verify_credentials", a.token)["id"].str.orEmpty()
            Network.Misskey -> a.extra ?: post("https://${a.host}/api/i", buildJsonObject { put("i", a.token) })["id"].str.orEmpty()
            Network.Bluesky -> a.extra ?: a.handle.removePrefix("@")
            Network.Private -> PrivateNet.me(a).id
            Network.Nostr -> a.token
            Network.Lemmy, Network.PeerTube -> a.handle.removePrefix("@")
            Network.Loops -> a.extra?.split('\n')?.getOrNull(2) ?: Loops.me(a.host, a.token)["id"].str.orEmpty()
            Network.Hubzilla -> "https://${a.host}/channel/${a.extra}"
        }
        return ProfileRef(a.network, if (a.network == Network.Bluesky) "bsky.app" else a.host, id, a.key)
    }

    /** A playable stream for [m]. PeerTube media point at the watch page, so ask the server for its HLS playlist or MP4. */
    fun playableUrl(p: Post, m: Media, shortSide: Int): String {
        if (p.network == Network.Private) return PrivateNet.absolute(m.url, p.host) ?: error(uiText.noPlayableStream)
        if (p.network == Network.Loops) return if (m.url == p.url) Loops.stream(p) else m.url
        if (p.network != Network.PeerTube) return m.url
        val v: JsonElement = get("https://${p.host}/api/v1/videos/${p.nativeId}")
        return peerTubeStream(v, shortSide) ?: error(uiText.noPlayableStream)
    }

    /** Prefer adaptive playback. For progressive downloads fit the display, falling back to the
     * smallest larger file, then an unlabelled source if no resolutions are provided. */
    internal fun peerTubeStream(video: JsonElement, shortSide: Int): String? {
        val playlists = video["streamingPlaylists"].list
        playlists.firstNotNullOfOrNull { it["playlistUrl"].str?.takeIf(String::isNotBlank) }?.let { return it }
        val files = (video["files"].list + playlists.flatMap { it["files"].list }).mapNotNull { file ->
            val url = file["fileUrl"].str?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            (file["resolution"]["id"].int ?: -1) to url
        }
        val sizes = files.filter { it.first > 0 }
        return (sizes.filter { it.first <= shortSide }.maxByOrNull { it.first }
            ?: sizes.minByOrNull { it.first } ?: files.firstOrNull())?.second
    }
}

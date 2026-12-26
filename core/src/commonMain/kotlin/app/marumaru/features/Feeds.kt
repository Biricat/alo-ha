package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.net.Page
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
    fun playableUrl(p: Post, m: Media): String {
        if (p.network == Network.Loops) return if (m.url == p.url) Loops.stream(p) else m.url
        if (p.network != Network.PeerTube) return m.url
        val v: JsonElement = get("https://${p.host}/api/v1/videos/${p.nativeId}")
        return v["streamingPlaylists"][0]["playlistUrl"].str
            ?: v["files"].list.maxByOrNull { it["resolution"]["id"].int ?: 0 }?.get("fileUrl").str
            ?: error("This video has no playable stream.")
    }
}

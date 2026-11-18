package app.marumaru.features

import app.marumaru.config.AppConfig
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.model.domainBlocked
import app.marumaru.net.Job
import app.marumaru.net.Page
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.call
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.http
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.activitypub.Ap
import app.marumaru.networks.bluesky.blueskyPerson
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPerson
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.networks.peertube.peertubeChannel
import app.marumaru.networks.peertube.peertubePost
import app.marumaru.text.compact
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A trending topic or hashtag. Tapping it searches, or opens [feed] when the network has a feed for it (Bluesky trends). */
/** [network] null: trending across the whole fediverse, not one network. */
data class Topic(val name: String, val detail: String?, val network: Network?, val feed: Showcase? = null)

/** A browsable feed-like thing: Bluesky custom feed, Misskey channel, Lemmy community, PeerTube channel. */
data class Showcase(
    val network: Network,
    val kind: String, // "feed", "channel", "community" — same kinds Feeds.fetch understands
    val param: String,
    val host: String,
    val title: String,
    val subtitle: String,
    val image: String?,
    val name: String = "", // Lemmy community name@host, used to find it on your own server when pinning
    /** A group that has to accept you before you're in. */
    val locked: Boolean = false,
)

data class NewsLink(val url: String, val title: String, val source: String, val image: String?)

data class DiscoverPage(
    val topics: List<Topic> = emptyList(),
    val people: List<Person> = emptyList(),
    val showcases: List<Showcase> = emptyList(),
    val links: List<NewsLink> = emptyList(),
    val posts: List<Post> = emptyList(),
    /** Cursor for more Popular posts (see [Sources.public]); null when there's nothing more. */
    val next: String? = null,
) {
    val isEmpty get() = topics.isEmpty() && people.isEmpty() && showcases.isEmpty() && links.isEmpty() && posts.isEmpty()
}

/** What each network offers for discovery, without needing an account (your own server is used when you have one). */
object Discover {

    /** Big open servers whose trends together stand in for the whole fediverse; your own server is asked first. */
    private val wide = mapOf(
        Network.Mastodon to listOf("mastodon.social", "mastodon.online", "mstdn.social", "mas.to", "mastodon.world", "fosstodon.org", "hachyderm.io", "infosec.exchange", "techhub.social"),
        Network.Misskey to listOf("misskey.io", "misskey.design", "sharkey.team"),
        Network.Pixelfed to listOf("pixelfed.social", "pixelfed.de", "pixey.org"),
    )

    /**
     * Asks [n]'s servers in waves: yours, then the big ones, then every other server in [n]'s directory, a dozen at a
     * time. [ask] gathers what one server has; [tick] runs as each server answers, so the page fills in as it goes.
     */
    private suspend fun waves(n: Network, a: Account?, tick: Ticker, ask: (String) -> Unit) = kotlinx.coroutines.coroutineScope {
        // The directory downloads while your server and the big ones are asked.
        val rest = async(kotlinx.coroutines.Dispatchers.IO) { beyond(n, a).second }
        // Slow (5 s) or failing servers are left out.
        suspend fun group(hosts: List<String>) = hosts.map { h ->
            launch {
                kotlinx.coroutines.withTimeoutOrNull(AppConfig.SERVER_TIMEOUT_MS) { runCatching { kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) { ask(h) } } }
                tick()
            }
        }.joinAll()
        group(yours(n, a))
        group(big(n, a))
        rest.await().chunked(AppConfig.SERVER_WAVE).forEach { group(it) }
        tick.flush()
    }

    /** Calls [block] at most every 0.4 s (the last call is kept for [flush]), so hundreds of answers don't redraw the screen hundreds of times. */
    private class Ticker(private val block: suspend () -> Unit) {
        private val lock = kotlinx.coroutines.sync.Mutex()
        private var last = 0L
        private var dirty = false

        suspend operator fun invoke() = lock.withLock {
            dirty = true
            if (System.currentTimeMillis() - last >= 400) fire()
        }

        suspend fun flush() = lock.withLock { if (dirty) fire() }

        private suspend fun fire() {
            last = System.currentTimeMillis()
            dirty = false
            block()
        }
    }

    /**
     * Asks every server of [n] in waves: yours, then the big ones, then the rest of its directory, a dozen at a time,
     * handing each server's answer to [onEach] the moment it comes. Slow (5 s) or failing servers are skipped.
     */
    suspend fun <T> everyServer(n: Network, a: Account?, ask: (String) -> T, onEach: suspend (String, T) -> Unit) = kotlinx.coroutines.coroutineScope {
        // The directory downloads while your server and the big ones are asked.
        val rest = async(kotlinx.coroutines.Dispatchers.IO) { beyond(n, a).second }
        suspend fun group(hosts: List<String>) = hosts.map { h ->
            launch {
                kotlinx.coroutines.withTimeoutOrNull(AppConfig.SERVER_TIMEOUT_MS) { runCatching { kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) { ask(h) } }.getOrNull() }
                    ?.let { onEach(h, it) }
            }
        }.joinAll()
        group(yours(n, a))
        group(big(n, a))
        rest.await().chunked(AppConfig.SERVER_WAVE).forEach { group(it) }
    }

    /** Networks made of many servers, whose trends Discover and Home gather server by server. */
    val fediverse = listOf(Network.Mastodon, Network.Misskey, Network.Pixelfed, Network.Friendica)

    /** Servers you've blocked (here or on an account): never asked, so their trends and timelines don't come in. */
    @Volatile var blockedServers: Set<String> = emptySet()
    private fun allowed(h: String) = !domainBlocked(h.lowercase(), blockedServers)

    private fun yours(n: Network, a: Account?) = listOfNotNull(a?.host, Browse.host(n)).distinct().filter(::allowed)

    /** [n]'s big servers that aren't yours. misskey.io is Japanese: only among them for Japanese. */
    private fun big(n: Network, a: Account?) = yours(n, a).toSet().let { own -> wide[n].orEmpty().filter { (it != "misskey.io" || Lang.target.startsWith("ja")) && it !in own && allowed(it) } }

    /** Each network's server directory, fetched once per run of the app. */
    private val directories = java.util.concurrent.ConcurrentHashMap<Network, List<String>>()

    /**
     * [n]'s servers past yours: the big ones, then every other server in its directory (biggest first). Blocking;
     * a directory that can't be reached just leaves the second list empty.
     */
    fun beyond(n: Network, a: Account?): Pair<List<String>, List<String>> {
        val big = big(n, a)
        val seen = (yours(n, a) + big).toMutableSet()
        val all = directories[n] ?: runCatching { Servers.directory(n).map { it.domain.lowercase() }.filter { it.isNotBlank() } }.getOrNull()?.also { directories[n] = it }.orEmpty()
        return big to all.filter { allowed(it) && seen.add(it) }
    }

    /** Recent answers of [trendingOn], so All and For you asking the same servers moments apart costs one request. */
    private val trendingSeen = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Post>>>()

    /** One page of what's trending on server [host] of [n] (Mastodon, Misskey, Pixelfed); [a]'s token is used when it's [a]'s server. */
    fun trendingOn(n: Network, host: String, a: Account?): List<Post> {
        val mine = a?.takeIf { it.host == host }
        val key = "$n|$host|${mine?.key}"
        trendingSeen[key]?.takeIf { System.currentTimeMillis() - it.first < AppConfig.TRENDING_CACHE_MS }?.let { return it.second }
        return when (n) {
            Network.Mastodon, Network.Friendica -> get("https://$host/api/v1/trends/statuses?limit=20", mine?.token).list.map { mastodonPost(n, host, it, mine?.key) }
            Network.Pixelfed -> get("https://$host/api/pixelfed/v2/discover/posts/trending?range=daily", mine?.token).list.map { mastodonPost(n, host, it, mine?.key) }
            Network.Misskey -> post("https://$host/api/notes/featured", buildJsonObject { put("limit", 20); mine?.let { put("i", it.token) } }).list.map { misskeyPost(it, host, mine?.key) }
            else -> emptyList()
        }.also {
            val now = System.currentTimeMillis()
            if (trendingSeen.size > AppConfig.TRENDING_KEEP) trendingSeen.entries.removeIf { e -> now - e.value.first > AppConfig.TRENDING_CACHE_MS }
            trendingSeen[key] = now to it
        }
    }

    /** One copy of each post (the same post trends on many servers), most engaged first. */
    private fun mergeTrending(posts: List<Post>): List<Post> =
        posts.groupBy { it.url ?: it.id }.values.map { copies -> copies.maxBy { (it.appreciations ?: 0) + (it.forwards ?: 0) } }
            .sortedByDescending { (it.appreciations ?: 0) + 2 * (it.forwards ?: 0) + (it.replies ?: 0) }

    /** What the showcase section is called on each network. */
    fun showcaseTitle(n: Network) = when (n) {
        Network.Bluesky -> "Popular feeds"
        Network.Lemmy -> "Communities"
        Network.Misskey, Network.PeerTube -> "Channels"
        Network.Friendica, Network.Hubzilla -> "Groups"
        else -> "Feeds"
    }

    /** A Bluesky feed generator view as a showcase. */
    private fun feedShowcase(f: kotlinx.serialization.json.JsonElement) = Showcase(
        Network.Bluesky, "feed", f["uri"].str.orEmpty(), "bsky.app", f["displayName"].str.orEmpty(),
        listOfNotNull("by @${f["creator"]["handle"].str}", f["likeCount"].int?.let { "${compact(it)} likes" }).joinToString(" · "),
        f["avatar"].str,
    )

    /** A Lemmy community view, as seen from server [h]. */
    private fun lemmyCommunity(cv: kotlinx.serialization.json.JsonElement, h: String): Showcase {
        val c = cv["community"]
        val name = "${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}"
        return Showcase(
            Network.Lemmy, "community", c["id"].str.orEmpty(), h, c["title"].str ?: c["name"].str.orEmpty(),
            listOfNotNull("c/$name", cv["counts"]["subscribers"].int?.let { "${compact(it)} subscribers" }).joinToString(" · "),
            c["icon"].str, name, locked = c["visibility"].str == "Private",
        )
    }

    private fun misskeyChannel(c: kotlinx.serialization.json.JsonElement, h: String) = Showcase(
        Network.Misskey, "channel", c["id"].str.orEmpty(), h, c["name"].str.orEmpty(),
        listOfNotNull(c["usersCount"].int?.let { "${compact(it)} members" }, h).joinToString(" · "), c["bannerUrl"].str,
    )

    private fun peertubeChannel(ch: kotlinx.serialization.json.JsonElement, h: String) = Showcase(
        Network.PeerTube, "channel", "${ch["name"].str}@${ch["host"].str}", h, ch["displayName"].str.orEmpty(), "@${ch["name"].str}@${ch["host"].str}",
        ch["avatars"].list.firstOrNull()?.let { it["fileUrl"].str ?: ("https://$h" + it["path"].str) },
    )

    /** [n]'s feeds, communities or channels matching [q] (from your own server where you have one); empty where it has none. */
    fun searchFeeds(n: Network, q: String, a: Account?, renewed: Renewed): List<Showcase> {
        val h = a?.host ?: Browse.host(n)
        return when (n) {
            Network.Bluesky -> Sources.bsky(a, renewed) { base, t ->
                get("$base/xrpc/app.bsky.unspecced.getPopularFeedGenerators?${query("query" to q, "limit" to "25")}", t)["feeds"].list.map(::feedShowcase)
            }
            Network.Lemmy -> get("https://$h/api/v3/search?${query("q" to q, "type_" to "Communities", "sort" to "TopAll", "limit" to "20")}", a?.token)["communities"].list
                .sortedByDescending { it["counts"]["subscribers"].int ?: 0 }.map { lemmyCommunity(it, h) }
            Network.Misskey -> post("https://$h/api/channels/search", buildJsonObject { put("query", q); put("limit", 20); a?.let { put("i", it.token) } }).list.map { misskeyChannel(it, h) }
            Network.PeerTube -> get("https://$h/api/v1/search/video-channels?${query("search" to q, "count" to "15")}")["data"].list.map { peertubeChannel(it, h) }
            Network.Friendica -> Groups.friendica(q)
            Network.Hubzilla -> Groups.hubzilla(q)
            else -> emptyList()
        }
    }

    /** Every section of a network's page is fetched at the same time; one that fails is just left empty. */
    /** Popular posts kept on a page; with every server answering there would otherwise be thousands. */
    private const val MAX_POSTS = 150

    /** Adds one server's trending tags to [into], summing how many people use each across servers. */
    private fun countTags(into: java.util.concurrent.ConcurrentHashMap<String, Int>, list: List<kotlinx.serialization.json.JsonElement>, name: String, count: (kotlinx.serialization.json.JsonElement) -> Int) =
        list.forEach { t -> t[name].str?.let { into.merge(it.lowercase(), count(t), Int::plus) } }

    private fun topTags(tags: Map<String, Int>, n: Network, unit: String) =
        tags.entries.sortedByDescending { it.value }.take(15).map { (tag, c) -> Topic("#$tag", "$c $unit", n) }

    /**
     * [n]'s Discover page. Every section, and on Mastodon, Misskey and Pixelfed every server ([waves]), lands as soon
     * as it answers: [emit] gets the page so far (at most every 0.4 s) and the finished page is returned.
     */
    suspend fun page(n: Network, a: Account?, renewed: Renewed = {}, emit: suspend (DiscoverPage) -> Unit = {}): DiscoverPage = kotlinx.coroutines.coroutineScope {
        var now: () -> DiscoverPage = { DiscoverPage() }
        val tick = Ticker { emit(now()) }
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val pending = mutableListOf<kotlinx.coroutines.Job>()
        // A section that shows up in the page the moment it answers.
        fun <T> soon(empty: T, load: suspend () -> T) = java.util.concurrent.atomic.AtomicReference(empty).also { ref ->
            pending += launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { load() }.onFailure { if (it !is kotlinx.coroutines.CancellationException) failures += it }.getOrNull()?.let { ref.set(it); tick() } }
        }
        fun posts() = java.util.concurrent.ConcurrentLinkedQueue<Post>()
        fun tags() = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val noPage = Page(emptyList(), null)
        when (n) {
            Network.Bluesky -> {
                fun xrpc(path: String) = Sources.bsky(a, renewed) { base, t -> get("$base/xrpc/$path", t) }
                val trends = soon(emptyList()) {
                    xrpc("app.bsky.unspecced.getTrends?limit=12")["trends"].list.mapNotNull { t ->
                        val name = t["displayName"].str ?: return@mapNotNull null
                        // A trend links to its own feed: /profile/<did>/feed/<rkey>
                        val feed = t["link"].str?.let { Regex("""/profile/([^/]+)/feed/([^/?]+)""").find(it) }?.let { m ->
                            Showcase(n, "feed", "at://${m.groupValues[1]}/app.bsky.feed.generator/${m.groupValues[2]}", "bsky.app", name, "Trending on Bluesky", null)
                        }
                        Topic(name, t["postCount"].int?.let { "${compact(it)} posts" }, n, feed)
                    }
                }
                val people = soon(emptyList()) { xrpc("app.bsky.actor.getSuggestions?limit=15")["actors"].list.map { blueskyPerson(it, a?.key) } }
                val feeds = soon(emptyList()) { xrpc("app.bsky.unspecced.getPopularFeedGenerators?limit=15")["feeds"].list.map(::feedShowcase) }
                val first = soon(noPage) { Sources.public(n, a, null, renewed) }
                now = { DiscoverPage(trends.get(), people.get(), feeds.get(), posts = first.get().posts, next = first.get().next) }
            }
            Network.Mastodon, Network.Friendica -> {
                val h = a?.host ?: Browse.host(n)
                // Friendica's groups, from its directory; Mastodon has none to list.
                val groups = soon(emptyList()) { if (n == Network.Friendica) Groups.friendicaListed() else emptyList() }
                val tags = tags()
                val links = java.util.concurrent.ConcurrentLinkedQueue<NewsLink>()
                val posts = posts()
                // The directory of everyone your server knows, not only its own members.
                val people = soon(emptyList()) { get("https://$h/api/v1/directory?local=false&order=active&limit=20", a?.token).list.map { mastodonPerson(n, h, it, a?.key) } }
                // More Popular posts: the federated timeline of your server (or the browse server).
                now = {
                    DiscoverPage(
                        topTags(tags, n, "people today"), people.get(), groups.get(),
                        links = links.filter { it.url.isNotBlank() }.distinctBy { it.url.substringBefore('?') }.take(12),
                        posts = mergeTrending(posts.toList()).take(MAX_POSTS), next = "tl:",
                    )
                }
                // Trends from server after server, merged: what the whole fediverse is talking about.
                waves(n, a, tick) { s ->
                    val t = a?.token.takeIf { a?.host == s }
                    runCatching { posts += get("https://$s/api/v1/trends/statuses?limit=20", t).list.map { mastodonPost(n, s, it, a?.key.takeIf { _ -> a?.host == s }) } }
                    runCatching { countTags(tags, get("https://$s/api/v1/trends/tags?limit=20", t).list, "name") { it["history"][0]["accounts"].str?.toIntOrNull() ?: 0 } }
                    runCatching {
                        get("https://$s/api/v1/trends/links?limit=8", t).list.forEach { l ->
                            links += NewsLink(l["url"].str.orEmpty(), l["title"].str.orEmpty(), l["provider_name"].str?.ifBlank { null } ?: cleanHost(l["url"].str.orEmpty()), l["image"].str)
                        }
                    }
                }
            }
            Network.Pixelfed -> {
                val posts = posts()
                now = {
                    val top = mergeTrending(posts.toList()).take(MAX_POSTS)
                    // Pixelfed has no public people directory; the authors of today's trending photos stand in.
                    DiscoverPage(people = top.distinctBy { it.handle }.take(15).map { Person(n, it.authorId, it.author, it.handle, it.avatar, it.host, via = it.via) }, posts = top, next = "tl:")
                }
                waves(n, a, tick) { s -> runCatching { posts += trendingOn(n, s, a) } }
            }
            Network.Misskey -> {
                val h = a?.host ?: Browse.host(n)
                val i = a?.token
                val tags = tags()
                val posts = posts()
                val people = soon(emptyList()) {
                    post("https://$h/api/users", buildJsonObject { put("sort", "+follower"); put("origin", "combined"); put("limit", 15); i?.let { put("i", it) } }).list.map { misskeyPerson(it, h, a?.key) }
                }
                val channels = soon(emptyList()) { post("https://$h/api/channels/featured", buildJsonObject { i?.let { put("i", it) } }).list.map { misskeyChannel(it, h) } }
                now = { DiscoverPage(topTags(tags, n, "people"), people.get(), channels.get(), posts = mergeTrending(posts.toList()).take(MAX_POSTS), next = "tl:") }
                waves(n, a, tick) { s ->
                    runCatching { posts += trendingOn(n, s, a) }
                    runCatching { countTags(tags, post("https://$s/api/hashtags/trend", buildJsonObject {}).list, "tag") { it["usersCount"].int ?: 0 } }
                }
            }
            Network.Lemmy -> {
                val h = a?.host ?: Browse.host(n)
                val communities = soon(emptyList()) { get("https://$h/api/v3/community/list?type_=All&sort=TopMonth&limit=20", a?.token)["communities"].list.map { lemmyCommunity(it, h) } }
                val first = soon(noPage) { Sources.public(n, a, null) }
                now = { DiscoverPage(showcases = communities.get(), posts = first.get().posts, next = first.get().next) }
            }
            Network.Hubzilla -> {
                // Hubzilla has no public timeline or trends: its public forums, and their newest posts.
                val forums = soon(emptyList()) { Groups.hubzilla(null) }
                val first = soon(noPage) { Groups.hubzillaPublic(null) }
                now = { DiscoverPage(showcases = forums.get(), posts = first.get().posts, next = first.get().next) }
            }
            Network.PeerTube -> {
                val h = a?.host ?: Browse.host(n)
                // Your server's trending videos show first; Sepia Search, which indexes every PeerTube server (the most
                // watched of the last few days), takes over when it answers.
                val local = soon(emptyList()) { get("https://$h/api/v1/videos?sort=-trending&count=25")["data"].list }
                val since = java.time.Instant.now().minus(java.time.Duration.ofDays(4)).toString()
                val wide = soon(emptyList()) { get("https://sepiasearch.org/api/v1/search/videos?" + query("count" to "30", "sort" to "-views", "startDate" to since, "nsfw" to "false"))["data"].list }
                now = {
                    val raw = wide.get().ifEmpty { local.get() }
                    // Channels behind today's trending videos, which beats PeerTube's unsorted channel list.
                    val channels = raw.mapNotNull { it["channel"] }.distinctBy { "${it["name"].str}@${it["host"].str}" }.take(12).map { peertubeChannel(it, h) }
                    DiscoverPage(showcases = channels, posts = raw.map { v -> (v["account"]["host"].str ?: h).let { vh -> peertubePost(vh, v, a?.key.takeIf { vh == a?.host }) } }, next = raw.size.takeIf { it > 0 }?.toString())
                }
            }
            Network.Loops -> {
                val mine = a?.takeIf { it.network == Network.Loops }
                val tags = tags()
                val posts = posts()
                // Every Loops server's trending tags and popular videos, merged; more come from your own For you.
                now = { DiscoverPage(topTags(tags, n, "videos"), posts = mergeTrending(posts.toList()).take(MAX_POSTS), next = mine?.let { "" }) }
                waves(n, a, tick) { s ->
                    runCatching { posts += Loops.public(s, mine?.takeIf { it.host == s }, null).posts }
                    runCatching { countTags(tags, get("https://$s/api/v1/explore/tags")["data"].list, "name") { it["count"].int ?: 0 } }
                }
            }
            Network.Private -> error("Private networks aren't in Discover.")
            Network.Nostr -> {
                val first = soon(noPage) { Sources.public(n, a, null) }
                now = { first.get().posts.let { posts -> DiscoverPage(people = posts.distinctBy { it.authorId }.take(15).map { Person(n, it.authorId, it.author, it.handle, it.avatar, "relays") }, posts = posts, next = first.get().next) } }
            }
        }
        pending.joinAll()
        // Nothing came at all and something failed: say why, rather than an empty page.
        now().also { if (it.isEmpty) failures.firstOrNull()?.let { e -> throw e } }
    }

    /** Posts in a showcase, page by page; signed in where the network allows it, without an account otherwise. */
    suspend fun posts(s: Showcase, a: Account?, cursor: String?, renewed: Renewed = {}): Page = if (s.kind == "group") { when (s.network) { Network.Friendica -> Ap.friendicaGroup(s.param); Network.Hubzilla -> Ap.hubzillaForum(s.param, cursor); else -> Ap.outbox(s.param, s.network, cursor) } } else when (s.network) {
        Network.Bluesky -> Sources.bsky(a, renewed) { base, t -> Paged.bluesky(base, "app.bsky.feed.getFeed?${query("feed" to s.param, "limit" to "30")}", t, a?.key, cursor) }
        Network.Misskey -> Paged.misskey(s.host, "channels/timeline", buildJsonObject { put("channelId", s.param); put("limit", 30); a?.takeIf { it.host == s.host }?.let { put("i", it.token) } }, a?.key, cursor)
        // A community is either an id on s.host or its name@server (from a post), which any Lemmy server can look up.
        Network.Lemmy -> Paged.lemmy(
            s.host, if ('@' in s.param) "community_name=${enc(s.param)}&sort=Hot" else "community_id=${s.param}&sort=Hot",
            a?.token.takeIf { a?.host == s.host }, a?.key, cursor,
        )
        // From the channel's own server: the server that listed it may not carry it.
        Network.PeerTube -> s.param.substringAfter('@', s.host).let { home -> Paged.peertube(home, "video-channels/${enc(s.param)}/videos?sort=-publishedAt", null, a?.key.takeIf { a?.host == home }, cursor) }
        else -> Page(emptyList(), null)
    }

    /** Turns a showcase into a pinnable feed for [a], finding Lemmy communities on your own server first. */
    fun pinnable(s: Showcase, a: Account): FeedSource? = when (s.network) {
        Network.Bluesky, Network.PeerTube -> FeedSource(a.key, s.network, if (s.network == Network.Bluesky) "feed" else "channel", s.param, s.title, s.subtitle)
        Network.Misskey -> if (a.host == s.host) FeedSource(a.key, s.network, "channel", s.param, s.title, s.subtitle) else null // channels are local to their server
        Network.Lemmy -> {
            val id = if (a.host == s.host && '@' !in s.param) s.param
                else get("https://${a.host}/api/v3/community?${query("name" to s.name.ifBlank { s.param })}", a.token)["community_view"]["community"]["id"].str
            id?.let { FeedSource(a.key, s.network, "community", it, s.title, s.subtitle) }
        }
        else -> null
    }
}

/**
 * FediBuzz (fedi.buzz) follows public posts from across the whole fediverse, not one server: what's trending
 * everywhere right now, and every server's posts for a hashtag (a Mastodon-compatible tag timeline).
 */
object FediBuzz {
    /** Hashtags trending across the fediverse, most surging first, in [lang] when FediBuzz has that language. */
    fun trendingTags(lang: String): List<String> {
        val page = runCatching { fetchHtml("https://fedi.buzz/in/$lang") }.getOrNull() ?: fetchHtml("https://fedi.buzz/")
        return Regex("""<h3>([^<]+)</h3>""").findAll(page).map { html(it.groupValues[1]).replace(" ", "") }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.toList()
    }

    private fun fetchHtml(url: String): String = http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", AppConfig.USER_AGENT).build()).execute().use {
        if (!it.isSuccessful) error("HTTP ${it.code}")
        it.body.string()
    }

    private val mastodonUrl = Regex("""^https://([^/]+)/@[^/]+/(\d+)$""")

    /** Recent public posts with #[tag] from every server FediBuzz sees. */
    fun tagPosts(tag: String, via: String? = null): List<Post> = tagPage(tag, via, null).posts

    /** A page of [tagPosts]: [cursor] null for the newest, then each page's [Page.next] (FediBuzz's own ids). */
    fun tagPage(tag: String, via: String?, cursor: String?): Page {
        val raw = get("https://fedi.buzz/api/v1/timelines/tag/${enc(tag.removePrefix("#"))}?limit=40" + (cursor?.let { "&max_id=${enc(it)}" } ?: "")).list
        return Page(raw.map { s -> fromBuzz(s, via) }, raw.lastOrNull()?.get("id").str)
    }

    private fun fromBuzz(s: kotlinx.serialization.json.JsonElement, via: String?): Post = s.let { s ->
            // Point each post at its own server (and its id there) so threads and actions work; others stay on FediBuzz.
            val m = mastodonUrl.find(s["url"].str.orEmpty())
            if (m != null) {
                val own = kotlinx.serialization.json.JsonObject((s as kotlinx.serialization.json.JsonObject) + ("id" to kotlinx.serialization.json.JsonPrimitive(m.groupValues[2])))
                mastodonPost(Network.Mastodon, m.groupValues[1], own, via)
            } else mastodonPost(Network.Mastodon, "fedi.buzz", s, via)
        }
}

package app.marumaru.features

import app.marumaru.config.Has
import app.marumaru.model.publicNetworks
import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.platform.ConcurrentLinkedQueue
import app.marumaru.platform.urlDecode
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.nostrPubkeyHex
import app.marumaru.model.threadsDomains
import app.marumaru.net.Page
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.enc
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.jsonList
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.net.unlessMissing
import app.marumaru.networks.bluesky.blueskyPost
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.lemmy.lemmyPost
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.networks.peertube.peertubePost
import app.marumaru.text.inline
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Opening mentions, hashtags and post links inside the app instead of a browser. Blocking; run on Dispatchers.IO. */
object Links {

    private val bskyPost = Regex("""^https://bsky\.app/profile/([^/]+)/post/([^/?#]+)""")
    private val bskyProfile = Regex("""^https://bsky\.app/profile/([^/?#]+)/?$""")
    private val bskyTag = Regex("""^https://bsky\.app/hashtag/([^/?#]+)""")
    private val mastodonStatus = Regex("""^https://([^/]+)/@[^/]+/(\d+)/?$""")
    private val pixelfedStatus = Regex("""^https://([^/]+)/p/[^/]+/(\d+)/?$""")
    private val misskeyNote = Regex("""^https://([^/]+)/notes/([a-z0-9]+)/?$""")
    private val lemmyPost = Regex("""^https://([^/]+)/post/(\d+)/?$""")
    private val fediProfile = Regex("""^https://([^/]+)/@([^/@?#]+)(?:@([^/?#]+))?/?$""")
    private val lemmyUser = Regex("""^https://([^/]+)/u/([^/?#]+)/?$""")
    private val wikipedia = Regex("""^https?://([a-z\-]+\.)(m\.)?wikipedia\.org/wiki/([^?#]+)""")
    private val fediTag = Regex("""^https://[^/]+/tags?/([^/?#]+)/?$""")

    /** A link to a post this app can show inline and open, or null. */
    fun isPostLink(url: String) = postLinks.any { it.containsMatchIn(url) }

    /** Only the networks this app has; the browser opens the rest. */
    private val postLinks = listOf(
        Network.Bluesky to bskyPost, Network.Mastodon to mastodonStatus, Network.Pixelfed to pixelfedStatus, Network.Misskey to misskeyNote, Network.Lemmy to lemmyPost,
    ).filter { it.first in publicNetworks }.map { it.second }

    /** The first post link in [p]'s text or links, for embedding it like a quote. */
    fun firstPostLink(p: Post): String? =
        (p.links.map { it.url } + listOfNotNull(p.card?.url) + Regex("""https?://[^\s<>"')\]]+""").findAll(p.body.ifEmpty { p.text }).map { it.value }.toList())
            .firstOrNull { isPostLink(it) }

    enum class External { Open, Confirm, Block }

    fun external(url: String): External {
        if (url.length > 8192 || url.any { it.isISOControl() } || url != url.trim()) return External.Block
        val scheme = url.substringBefore(':', "").lowercase()
        return when (scheme) {
            "http", "https" -> if (url.startsWith("$scheme://", true)) External.Open else External.Block
            "mailto" -> External.Open
            "", "file", "content", "data", "javascript", "intent", Brand.SCHEME, "marumaru" -> External.Block
            else -> if (Regex("[a-z][a-z0-9+.-]*").matches(scheme)) External.Confirm else External.Block
        }
    }

    sealed interface Target {
        data class Tag(val tag: String) : Target
        data class User(val network: Network?, val host: String, val handle: String) : Target
        data class PostAt(val url: String) : Target
        data class Wiki(val host: String, val title: String) : Target
    }

    /** What an in-app link points at, or null to let the browser have it. */
    private val malformedEscape = Regex("%(?![a-fA-F0-9]{2})")

    fun parse(url: String): Target? {
        if (url.length > 8192 || malformedEscape.containsMatchIn(url)) return null
        return try { parseTarget(url) } catch (_: IllegalArgumentException) { null }
    }

    private fun parseTarget(url: String): Target? {
        if (url.startsWith("${Brand.SCHEME}://tag/")) return Target.Tag(urlDecode(url.removePrefix("${Brand.SCHEME}://tag/")))
        if (url.startsWith("${Brand.SCHEME}://user/")) {
            val parts = url.removePrefix("${Brand.SCHEME}://user/").split('/', limit = 3)
            if (parts.size != 3 || parts.last().isBlank()) return null
            val (net, host, handle) = parts.map { urlDecode(it) }
            return Target.User(runCatching { Network.valueOf(net) }.getOrNull(), host, handle)
        }
        if (url == "${Brand.SCHEME}://raw") return null
        wikipedia.find(url)?.let { m -> return Target.Wiki(m.groupValues[1] + "wikipedia.org", urlDecode(m.groupValues[3]).substringBefore('#')) }
        if (Network.Bluesky in publicNetworks) bskyTag.find(url)?.let { return Target.Tag(urlDecode(it.groupValues[1])) }
        if (isPostLink(url)) return Target.PostAt(url)
        if (Network.Bluesky in publicNetworks) bskyProfile.find(url)?.let { return Target.User(Network.Bluesky, "bsky.app", it.groupValues[1]) }
        if (Has.fediverse) fediTag.find(url)?.let { return Target.Tag(urlDecode(it.groupValues[1])) }
        if (Has.fediverse) fediProfile.find(url)?.let { m -> return Target.User(null, m.groupValues[1], m.groupValues[2] + "@" + m.groupValues[3].ifEmpty { m.groupValues[1] }) }
        if (Network.Lemmy in publicNetworks) lemmyUser.find(url)?.let { m -> return Target.User(Network.Lemmy, m.groupValues[1], m.groupValues[2].let { if ('@' in it) it else "$it@${m.groupValues[1]}" }) }
        return null
    }

    /** Where [handle]'s profile is. With no [network] (a bare fediverse link), Mastodon's API is tried, then Misskey's. */
    fun profile(network: Network?, host: String, handle: String, accounts: List<Account>): ProfileRef {
        val h = handle.removePrefix("@")
        val via = { n: Network -> accounts.firstOrNull { it.network == n && it.host == host }?.key }
        fun mastodon(n: Network): ProfileRef {
            val acct = if (h.substringAfter('@', "") == host) h.substringBefore('@') else h
            val id = get("https://$host/api/v1/accounts/lookup?${query("acct" to acct)}")["id"].str ?: error("$host couldn't find @$h.")
            return ProfileRef(n, host, id, via(n))
        }
        fun misskey(): ProfileRef {
            val (user, server) = h.split('@').let { it[0] to it.getOrNull(1) }
            val id = post("https://$host/api/users/show", buildJsonObject { put("username", user); server?.takeIf { it != host }?.let { put("host", it) } })["id"].str
                ?: error("$host couldn't find @$h.")
            return ProfileRef(Network.Misskey, host, id, via(Network.Misskey))
        }
        // Servers without a public API of their own (Threads, for one) are read through your fediverse server, which fetches them.
        fun viaAccount(): ProfileRef {
            accounts.firstOrNull { it.network in setOf(Network.Mastodon, Network.Friendica, Network.Pixelfed) }?.let { a ->
                val id = get("https://${a.host}/api/v2/search?${query("q" to "@$h", "resolve" to "true", "type" to "accounts", "limit" to "1")}", a.token)["accounts"][0]["id"].str
                    ?: error("${a.host} couldn't find @$h. It may block $host.")
                return ProfileRef(a.network, a.host, id, a.key)
            }
            accounts.firstOrNull { it.network == Network.Misskey }?.let { a ->
                val (user, server) = h.split('@').let { it[0] to it.getOrNull(1) }
                val id = post("https://${a.host}/api/users/show", buildJsonObject { put("i", a.token); put("username", user); server?.let { put("host", it) } })["id"].str
                    ?: error("${a.host} couldn't find @$h. It may block $host.")
                return ProfileRef(Network.Misskey, a.host, id, a.key)
            }
            error("Sign in to a Mastodon or Misskey account to see @$h. $host can only be read through a fediverse server.")
        }
        if (host in threadsDomains || h.substringAfter('@', "") in threadsDomains) return viaAccount()
        return when (network) {
            Network.Bluesky -> ProfileRef(Network.Bluesky, "bsky.app", h, accounts.firstOrNull { it.network == Network.Bluesky }?.key)
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> mastodon(network)
            Network.Misskey -> misskey()
            Network.Lemmy -> ProfileRef(Network.Lemmy, host, if ('@' in h) h else "$h@$host", via(Network.Lemmy))
            Network.PeerTube -> ProfileRef(Network.PeerTube, host, if ('@' in h) h else "$h@$host", via(Network.PeerTube))
            Network.Loops -> ProfileRef(Network.Loops, host, if ('@' in h) h else "$h@$host", via(Network.Loops), handle = "@" + (if ('@' in h) h else "$h@$host"))
            Network.Hubzilla -> ProfileRef(Network.Hubzilla, host, "https://$host/channel/${h.substringBefore('@')}", null)
            Network.Private -> null ?: error("Open private profiles from their posts.")
            Network.Nostr -> ProfileRef(Network.Nostr, "relays", nostrPubkeyHex(h) ?: h, null)
            null -> runCatching { mastodon(Network.Mastodon) }.recoverCatching { misskey() }.getOrElse { viaAccount() }
        }
    }

    /** The post behind a post link, fetched from its own server without signing in. */
    fun post(url: String): Post? {
        bskyPost.find(url)?.let { m ->
            val actor = m.groupValues[1]
            val did = if (actor.startsWith("did:")) actor else get("https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?${query("handle" to actor)}")["did"].str ?: return null
            val p = get("https://public.api.bsky.app/xrpc/app.bsky.feed.getPosts?${query("uris" to "at://$did/app.bsky.feed.post/${m.groupValues[2]}")}")["posts"][0] ?: return null
            return blueskyPost(p, null)
        }
        mastodonStatus.find(url)?.let { m -> return mastodonPost(Network.Mastodon, m.groupValues[1], get("https://${m.groupValues[1]}/api/v1/statuses/${m.groupValues[2]}"), null) }
        pixelfedStatus.find(url)?.let { m -> return mastodonPost(Network.Pixelfed, m.groupValues[1], get("https://${m.groupValues[1]}/api/v1/statuses/${m.groupValues[2]}"), null) }
        misskeyNote.find(url)?.let { m ->
            return misskeyPost(post("https://${m.groupValues[1]}/api/notes/show", buildJsonObject { put("noteId", m.groupValues[2]) }), m.groupValues[1], null)
        }
        lemmyPost.find(url)?.let { m ->
            return get("https://${m.groupValues[1]}/api/v3/post?id=${m.groupValues[2]}")["post_view"]?.let { lemmyPost(it, m.groupValues[1], null) }
        }
        return null
    }

    /** Recent posts with #[tag] from every network that can search tags, newest first. */
    /**
     * One page of #[tag] from one source, newest first; [cursor] null for the newest, then each page's [Page.next].
     * [key] is "Mastodon|host", "Pixelfed|host" or "Misskey|host" for one server, or "Bluesky", "PeerTube" (Sepia
     * Search, every PeerTube server), "Fediverse" (FediBuzz, every server it sees) or "Nostr".
     */
    suspend fun tagPage(key: String, tag: String, accounts: List<Account>, renewed: Renewed, cursor: String?): Page {
        val t = tag.removePrefix("#")
        fun acct(n: Network) = accounts.firstOrNull { it.network == n }
        val name = key.substringBefore('|')
        val host = key.substringAfter('|', "")
        return when (name) {
            "Friendica" -> {
                // Friendica shows tags only to people signed in there.
                val mine = acct(Network.Friendica)?.takeIf { it.host == host } ?: error("Sign in to see #$t on Friendica servers.")
                Paged.mastodon(Network.Friendica, host, "/api/v1/timelines/tag/${enc(t)}?limit=30", mine.token, mine.key, cursor)
            }
            "Mastodon", "Pixelfed" -> {
                val n = Network.valueOf(name)
                val mine = acct(n)?.takeIf { it.host == host }
                // Signed out, Pixelfed only answers tags through its discover page (numbered pages).
                if (n == Network.Pixelfed && mine == null) Pixelfed.tagPage(host, t, cursor)
                else Paged.mastodon(n, host, "/api/v1/timelines/tag/${enc(t)}?limit=30", mine?.token, mine?.key, cursor)
            }
            "Misskey" -> {
                val mine = acct(Network.Misskey)?.takeIf { it.host == host }
                Paged.misskey(host, "notes/search-by-tag", buildJsonObject { put("tag", t); put("limit", 30); mine?.let { put("i", it.token) } }, mine?.key, cursor)
            }
            "Bluesky" -> {
                val a = acct(Network.Bluesky)
                val path = "app.bsky.feed.searchPosts?${query("q" to "#$t", "limit" to "30", "sort" to "latest")}" + (cursor?.let { "&cursor=${enc(it)}" } ?: "")
                val r = if (a != null) Sources.authed(a, renewed) { tok -> get("https://${a.host}/xrpc/$path", tok) } else get("https://public.api.bsky.app/xrpc/$path")
                val posts = r["posts"].list.map { blueskyPost(it, a?.key) }
                Page(posts, r["cursor"].str?.takeIf { posts.isNotEmpty() })
            }
            "PeerTube" -> {
                val start = cursor?.toIntOrNull() ?: 0
                val q = query("tagsOneOf" to t, "count" to "30", "sort" to "-publishedAt", "start" to start.toString())
                val h = acct(Network.PeerTube)?.host ?: Browse.host(Network.PeerTube)
                val list = runCatching { get("https://sepiasearch.org/api/v1/search/videos?$q")["data"].list }.getOrNull()?.takeIf { it.isNotEmpty() || start > 0 }
                    ?: get("https://$h/api/v1/search/videos?$q")["data"].list
                Page(list.map { v -> (v["account"]["host"].str ?: h).let { vh -> peertubePost(vh, v, null) } }, if (list.isEmpty()) null else (start + list.size).toString())
            }
            // Loops only has feeds for its trending tags; any other tag is simply not there.
            "Loops" -> acct(Network.Loops).let { mine -> unlessMissing { Loops.tag(host.ifEmpty { mine?.host ?: Browse.host(Network.Loops) }, t, mine, cursor) } ?: Page(emptyList(), null) }
            "Fediverse" -> FediBuzz.tagPage(t, acct(Network.Mastodon)?.key, cursor)
            "Nostr" -> Paged.nostr("""{"kinds":[1],"#t":${jsonList(listOf(t.lowercase()))},"limit":40}""", acct(Network.Nostr)?.key, false, cursor)
            else -> Page(emptyList(), null)
        }
    }

    /**
     * Recent posts with #[tag] from every network that can look tags up, newest first. With [only], just that
     * network (Mastodon includes the fediverse-wide FediBuzz timeline). [onPage] gets each source's first page as it
     * answers, with its key ([tagPage]) for the pages after it. With [allServers], Mastodon, Pixelfed and Misskey ask
     * every one of their servers in waves ([Discover.everyServer]); otherwise just one server each.
     */
    suspend fun tag(
        tag: String, accounts: List<Account>, renewed: Renewed, only: Network? = null, allServers: Boolean = false,
        onPage: suspend (key: String, page: Page) -> Unit = { _, _ -> },
    ): Pair<List<Post>, List<String>> = coroutineScope {
        fun acct(n: Network) = accounts.firstOrNull { it.network == n }
        val found = ConcurrentLinkedQueue<Post>()
        val errors = ConcurrentLinkedQueue<String>()
        suspend fun from(key: String) = runCatching { tagPage(key, tag, accounts, renewed, null) }
            .onSuccess { found += it.posts; onPage(key, it) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; errors += "${key.substringBefore('|')}: ${it.friendly}" }
        suspend fun servers(n: Network) {
            if (!allServers) return from("${n.name}|${acct(n)?.host ?: Browse.host(n)}").let { }
            // Each server's request runs inside everyServer's five seconds, so a slow one holds nothing up.
            Discover.everyServer(n, acct(n), { h -> kotlinx.coroutines.runBlocking { tagPage("${n.name}|$h", tag, accounts, renewed, null) } }) { h, page ->
                found += page.posts
                onPage("${n.name}|$h", page)
            }
        }
        val sources: List<Pair<String, suspend () -> Unit>> = listOf(
            "Mastodon" to suspend { servers(Network.Mastodon) },
            "Pixelfed" to suspend { servers(Network.Pixelfed) },
            "Bluesky" to suspend { from("Bluesky").let { } },
            "Misskey" to suspend { servers(Network.Misskey) },
            "PeerTube" to suspend { from("PeerTube").let { } },
            "Loops" to suspend { servers(Network.Loops) },
            // Every fediverse server's posts with the tag, not only your own server's view.
            "Fediverse" to suspend { from("Fediverse").let { } },
            "Nostr" to suspend { from("Nostr").let { } },
            "Friendica" to suspend { from("Friendica|${acct(Network.Friendica)?.host.orEmpty()}").let { } },
        )
        // The whole fediverse's posts with the tag (Friendica's among them) also answer for Mastodon and Friendica.
        val fediverse = setOf(Network.Mastodon, Network.Friendica)
        sources.filter { (label, _) -> if (label == "Fediverse") publicNetworks.any { it in fediverse } else publicNetworks.any { it.label == label } }
            .filter { (label, _) -> label != "Friendica" || only == Network.Friendica || acct(Network.Friendica) != null }
            .filter { (label, _) -> only == null || label == only.label || (label == "Fediverse" && only in fediverse) }
            .map { (_, run) -> async(kotlinx.coroutines.Dispatchers.IO) { run() } }.awaitAll()
        found.distinctBy { it.url ?: it.id }.sortedByDescending { it.createdAt } to errors.toList()
    }
}

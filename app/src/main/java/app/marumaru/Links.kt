package app.marumaru

import kotlinx.coroutines.async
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
    fun isPostLink(url: String) = listOf(bskyPost, mastodonStatus, pixelfedStatus, misskeyNote, lemmyPost).any { it.containsMatchIn(url) }

    /** The first post link in [p]'s text or links, for embedding it like a quote. */
    fun firstPostLink(p: Post): String? =
        (p.links.map { it.url } + listOfNotNull(p.card?.url) + Regex("""https?://[^\s<>"')\]]+""").findAll(p.body.ifEmpty { p.text }).map { it.value }.toList())
            .firstOrNull { isPostLink(it) }

    sealed interface Target {
        data class Tag(val tag: String) : Target
        data class User(val network: Network?, val host: String, val handle: String) : Target
        data class PostAt(val url: String) : Target
        data class Wiki(val host: String, val title: String) : Target
    }

    /** What an in-app link points at, or null to let the browser have it. */
    fun parse(url: String): Target? {
        if (url.startsWith("marumaru://tag/")) return Target.Tag(java.net.URLDecoder.decode(url.removePrefix("marumaru://tag/"), "UTF-8"))
        if (url.startsWith("marumaru://user/")) {
            val (net, host, handle) = url.removePrefix("marumaru://user/").split('/', limit = 3).map { java.net.URLDecoder.decode(it, "UTF-8") }
            return Target.User(runCatching { Network.valueOf(net) }.getOrNull(), host, handle)
        }
        if (url == "marumaru://raw") return null
        wikipedia.find(url)?.let { m -> return Target.Wiki(m.groupValues[1] + "wikipedia.org", java.net.URLDecoder.decode(m.groupValues[3], "UTF-8").substringBefore('#')) }
        bskyTag.find(url)?.let { return Target.Tag(java.net.URLDecoder.decode(it.groupValues[1], "UTF-8")) }
        if (isPostLink(url)) return Target.PostAt(url)
        bskyProfile.find(url)?.let { return Target.User(Network.Bluesky, "bsky.app", it.groupValues[1]) }
        fediTag.find(url)?.let { return Target.Tag(java.net.URLDecoder.decode(it.groupValues[1], "UTF-8")) }
        fediProfile.find(url)?.let { m -> return Target.User(null, m.groupValues[1], m.groupValues[2] + "@" + m.groupValues[3].ifEmpty { m.groupValues[1] }) }
        lemmyUser.find(url)?.let { m -> return Target.User(Network.Lemmy, m.groupValues[1], m.groupValues[2].let { if ('@' in it) it else "$it@${m.groupValues[1]}" }) }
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
            accounts.firstOrNull { it.network == Network.Mastodon || it.network == Network.Pixelfed }?.let { a ->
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
            Network.Mastodon, Network.Pixelfed -> mastodon(network)
            Network.Misskey -> misskey()
            Network.Lemmy -> ProfileRef(Network.Lemmy, host, if ('@' in h) h else "$h@$host", via(Network.Lemmy))
            Network.PeerTube -> ProfileRef(Network.PeerTube, host, if ('@' in h) h else "$h@$host", via(Network.PeerTube))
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
     * With [only], just that network (Mastodon includes the fediverse-wide FediBuzz timeline). [onSource] gets each
     * source's posts as it answers. With [allServers], Mastodon, Pixelfed and Misskey ask every one of their servers
     * in waves ([Discover.everyServer]), each server's posts arriving as it answers; otherwise just one server each.
     */
    suspend fun tag(tag: String, accounts: List<Account>, renewed: Renewed, only: Network? = null, allServers: Boolean = false, onSource: suspend (List<Post>) -> Unit = {}): Pair<List<Post>, List<String>> = coroutineScope {
        val t = tag.removePrefix("#")
        fun acct(n: Network) = accounts.firstOrNull { it.network == n }
        // One server's posts with the tag, as [n]; your token only on your own server.
        fun ask(n: Network, h: String): List<Post> {
            val a = acct(n)?.takeIf { it.host == h }
            return when (n) {
                Network.Misskey -> post("https://$h/api/notes/search-by-tag", buildJsonObject { put("tag", t); put("limit", 30); a?.let { put("i", it.token) } }).list.map { misskeyPost(it, h, a?.key) }
                else -> get("https://$h/api/v1/timelines/tag/${enc(t)}?limit=30", a?.token).list.map { mastodonPost(n, h, it, a?.key) }
            }
        }
        suspend fun servers(n: Network): List<Post> {
            if (!allServers) return ask(n, acct(n)?.host ?: Browse.host(n))
            val found = java.util.concurrent.ConcurrentLinkedQueue<Post>()
            Discover.everyServer(n, acct(n), { h -> ask(n, h) }) { _, posts -> found += posts; onSource(posts) }
            return found.toList()
        }
        val jobs: List<Pair<String, suspend () -> List<Post>>> = listOf(
            "Mastodon" to suspend { servers(Network.Mastodon) },
            "Pixelfed" to suspend { servers(Network.Pixelfed) },
            "Bluesky" to suspend {
                val a = acct(Network.Bluesky)
                val path = "app.bsky.feed.searchPosts?${query("q" to "#$t", "limit" to "30", "sort" to "latest")}"
                (if (a != null) Sources.authed(a, renewed) { tok -> get("https://${a.host}/xrpc/$path", tok) } else get("https://public.api.bsky.app/xrpc/$path"))["posts"].list.map { blueskyPost(it, a?.key) }
            },
            "Misskey" to suspend { servers(Network.Misskey) },
            // Sepia Search indexes every PeerTube server; one server's own search is the fallback.
            "PeerTube" to suspend {
                val h = acct(Network.PeerTube)?.host ?: Browse.host(Network.PeerTube)
                val q = query("tagsOneOf" to t, "count" to "30", "sort" to "-publishedAt")
                (runCatching { get("https://sepiasearch.org/api/v1/search/videos?$q")["data"].list }.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?: get("https://$h/api/v1/search/videos?$q")["data"].list).map { v -> (v["account"]["host"].str ?: h).let { vh -> peertubePost(vh, v, null) } }
            },
            // Every fediverse server's posts with the tag, not only your own server's view.
            "Fediverse" to suspend { FediBuzz.tagPosts(t, acct(Network.Mastodon)?.key) },
            "Nostr" to suspend { nostrFeed("""{"kinds":[1],"#t":[${jsonList(listOf(t.lowercase()))}],"limit":40}""", acct(Network.Nostr)?.key).let { it } },
        )
        val wanted = jobs.filter { (label, _) -> only == null || label == only.label || (label == "Fediverse" && only == Network.Mastodon) }
        // Servers asked one by one have already handed over their posts; the rest hand theirs over when they answer.
        val streamed = if (allServers) setOf("Mastodon", "Pixelfed", "Misskey") else emptySet()
        val results = wanted.map { (label, job) -> async(kotlinx.coroutines.Dispatchers.IO) { label to runCatching { job() }.onSuccess { if (label !in streamed) onSource(it) } } }.map { it.await() }
        results.flatMap { it.second.getOrNull().orEmpty() }.distinctBy { it.url ?: it.id }.sortedByDescending { it.createdAt } to
            results.mapNotNull { (l, r) -> r.exceptionOrNull()?.let { "$l: ${it.message}" } }
    }
}

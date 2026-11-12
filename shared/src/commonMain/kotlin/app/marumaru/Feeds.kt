package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Network-specific feeds beyond the home timeline, plus a few per-account lookups. Blocking; run on Dispatchers.IO. */
object Feeds {

    /** A private network's own Home tab: everything posted there, newest first. */
    fun privateNetworkTab(a: Account) = FeedSource(a.key, a.network, "network", "", PrivateNet.of(a).name, "Everything on ${PrivateNet.of(a).name}, newest first")

    /** Every extra feed [a] can pin: built-in timelines first, then the account's own lists, feeds, antennas, communities, channels. */
    suspend fun available(a: Account): List<FeedSource> {
        a.network.client?.timeline?.let { return it.feeds(a) }
        fun src(kind: String, param: String, title: String, subtitle: String = "") = FeedSource(a.key, a.network, kind, param, title, subtitle)
        val h = "https://${a.host}"
        return when (a.network) {
            Network.Hubzilla -> emptyList()
            Network.Private -> listOf(privateNetworkTab(a))
            Network.Nostr -> listOf(src("global", "", "Global", "Latest notes on public relays"))
            else -> emptyList()
        }
    }

    suspend fun fetch(f: FeedSource, a: Account, cursor: String?): Page {
        a.network.client?.timeline?.let { return it.feed(f, a, cursor) }
        val h = a.host
        return when (a.network) {
            Network.Hubzilla -> Hubzilla.home(a, cursor)
            Network.Private -> if (f.kind == "network") PrivateNet.everything(a, cursor) else PrivateNet.feed(a, cursor)
            Network.Nostr -> Paged.nostr("""{"kinds":[1],"limit":80}""", a.key, skipBots = true, cursor)
            else -> Page(emptyList(), null)
        }
    }

    /** Where [a]'s own profile lives. Older Mastodon/Misskey sign-ins didn't store the account id, so look it up. */
    suspend fun ownProfile(a: Account): ProfileRef {
        val id = a.network.client?.timeline?.ownId(a) ?: when (a.network) {
            Network.Private -> PrivateNet.me(a).id
            Network.Nostr -> a.token
            Network.Hubzilla -> "https://${a.host}/channel/${a.extra}"
            else -> error("unreachable: ported networks return above")
        }
        return ProfileRef(a.network, a.network.client?.timeline?.profileHost(a) ?: a.host, id, a.key)
    }

    /** A playable stream for [m]. PeerTube media point at the watch page, so ask the server for its HLS playlist or MP4. */
    suspend fun playableUrl(p: Post, m: Media): String {
        return p.network.client?.timeline?.playable(p, m) ?: m.url
    }
}

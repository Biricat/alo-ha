package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A server in a network's public directory. */
data class ServerInfo(
    val network: Network,
    val domain: String,
    val name: String,
    val description: String,
    val users: Int? = null,
    val open: Boolean? = null,
    val approval: Boolean = false,
    val image: String? = null,
    val languages: List<String> = emptyList(),
    /** For Misskey-family servers: which fork it runs (Sharkey, Firefish, ...). */
    val software: String? = null,
)

/** What a server says about itself before you join or sign in. */
data class ServerDetails(
    val info: ServerInfo,
    /** The server's own description, in [aboutFormat] (HTML on Mastodon-likes and Misskey, Markdown on Lemmy and PeerTube). */
    val about: String,
    val aboutFormat: TextFormat = TextFormat.Html,
    val rules: List<String>,
    val admin: String?,
    val contact: String?,
    val version: String?,
    /** Lemmy: the question new members answer when sign-ups need approval. */
    val question: String? = null,
    val captcha: Boolean = false,
    val emailRequired: Boolean = false,
)

data class Captcha(val uuid: String, val png: ByteArray)

/** Signing up only needs the result: either you're signed in, or the server sent an email or is reviewing the request. */
sealed interface SignUpResult {
    data class SignedIn(val account: Account) : SignUpResult
    data class Pending(val message: String) : SignUpResult
}

/** Which server each network is browsed from when you have no account there. Set from the server picker. */
object Browse {
    @kotlin.concurrent.Volatile var hosts: Map<Network, String> = emptyMap()

    fun host(n: Network): String = hosts[n] ?: default(n, Locales.target.substringBefore('-'))

    /**
     * A default server that speaks [lang] (your translation language, which starts as the phone's) and shares its public
     * posts with signed-out apps. shortcut: a handful of languages; others get the big general servers.
     */
    fun default(n: Network, lang: String): String = n.client.directory?.defaultServer(lang)
        ?: if (n.client.federation == Federation.Nostr) "relays" else error("${n.label} has no servers.")
}

/** Server directories, server details and sign-up. */
object Servers {

    fun hasDirectory(n: Network) = n.client.directory != null

    /** Servers running [slug] (a Misskey fork, Friendica, Hubzilla), from FediDB ([pages] of 40 each), as [n]'s. */
    suspend fun forkServers(slug: String, pages: Int, n: Network = Network.Misskey): List<ServerInfo> {
        val out = mutableListOf<ServerInfo>()
        var url: String? = "https://api.fedidb.org/v1/servers?software=$slug&limit=40"
        repeat(pages) {
            val r = runCatching { Req(url ?: return@repeat).fetch() }.getOrNull() ?: return@repeat
            r["data"].list.forEach {
                val host = it["domain"].str ?: return@forEach
                out += ServerInfo(n, host, host, it["description"].str.orEmpty(), it["stats"]["user_count"].int, it["open_registration"].bool, false,
                    it["banner_url"].str, software = it["software"]["name"].str)
            }
            url = r["links"]["next"].str
        }
        return out
    }

    suspend fun directory(n: Network): List<ServerInfo> = n.client.directory?.servers().orEmpty()

    suspend fun details(n: Network, host: String): ServerDetails {
        return (n.client.directory ?: error("${n.label} has no servers.")).details(host)
    }

    /** What a server's NodeInfo says about it, for networks with no richer server API. */
    suspend fun nodeinfoDetails(n: Network, host: String): ServerDetails {
        val info = Req("https://$host/nodeinfo/2.0").fetch()
        return ServerDetails(
            ServerInfo(n, host, info["metadata"]["nodeName"].str ?: host, "", info["usage"]["users"]["total"].int, info["openRegistrations"].bool),
            about = "", rules = emptyList(), admin = null, contact = null, version = info["software"]["version"].str,
        )
    }

    /** The server's own sign-up page, for networks whose sign-up needs a browser (captchas, email checks). */
    fun signUpPage(n: Network, host: String): String = (n.client.directory ?: error("${n.label} has no servers.")).signUpPage(host)

    /** Networks whose sign-up runs inside MaruMaru. */
    fun nativeSignUp(n: Network) = n == Network.Nostr || n.client.directory?.nativeSignUp == true


}

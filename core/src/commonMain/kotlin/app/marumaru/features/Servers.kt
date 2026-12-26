package app.marumaru.features

import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.platform.base64Decode
import kotlin.concurrent.Volatile
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.TextFormat
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.float
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.str
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.text.plainMarkdown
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
    @Volatile var hosts: Map<Network, String> = emptyMap()

    fun host(n: Network): String = hosts[n] ?: Brand.servers[n.name] ?: default(n, Lang.target.substringBefore('-'))

    /**
     * A default server that speaks [lang] (your translation language, which starts as the phone's) and shares its public
     * posts with signed-out apps. shortcut: a handful of languages; others get the big general servers.
     */
    fun default(n: Network, lang: String): String = when (n) {
        Network.Mastodon -> mapOf("de" to "norden.social", "fr" to "piaille.fr", "it" to "mastodon.uno", "es" to "masto.es")[lang] ?: "mastodon.world"
        Network.Misskey -> mapOf("ja" to "misskey.io", "de" to "misskey.de")[lang] ?: "misskey.social"
        Network.Pixelfed -> if (lang == "de") "pixelfed.de" else "pixelfed.social"
        Network.Lemmy -> mapOf("de" to "feddit.org", "fr" to "jlai.lu")[lang] ?: "lemmy.world"
        Network.PeerTube -> if (lang == "fr") "framatube.org" else "tilvids.com"
        Network.Bluesky -> "bsky.social"
        Network.Private -> "private"
        Network.Nostr -> "relays"
        Network.Friendica -> "friendica.world"
        Network.Hubzilla -> "hub.netzgemeinde.eu"
        Network.Loops -> "loops.video"
    }
}

/** Server directories, server details and sign-up. Blocking; run on Dispatchers.IO. */
object Servers {

    fun hasDirectory(n: Network) = n != Network.Nostr

    private fun misskeyDirectory(): List<ServerInfo> = get("https://instanceapp.misskey.page/instances.json")["instancesInfos"].list
            .filter { it["isAlive"].bool }
            .sortedByDescending { it["value"].float ?: 0f }
            .take(150)
            .map {
                val host = it["url"].str.orEmpty()
                ServerInfo(Network.Misskey, host, it["name"].str ?: host, it["description"].str.orEmpty(), it["nodeinfo"]["usage"]["users"]["total"].int,
                    it["nodeinfo"]["openRegistrations"].str?.toBooleanStrictOrNull(), false,
                    if (it["banner"].bool) "https://instanceapp.misskey.page/instance-banners/$host.webp" else null, it["langs"].list.mapNotNull { l -> l.str }, software = "Misskey")
            }

    /** Misskey forks that keep its API, by their FediDB name. */
    private val misskeyForks = listOf("sharkey" to 3, "iceshrimp" to 1, "cherrypick" to 1, "firefish" to 1, "catodon" to 1, "foundkey" to 1)

    /** Servers running [slug] (a Misskey fork, Friendica, Hubzilla), from FediDB ([pages] of 40 each), as [n]'s. */
    private fun forkServers(slug: String, pages: Int, n: Network = Network.Misskey): List<ServerInfo> {
        val out = mutableListOf<ServerInfo>()
        var url: String? = "https://api.fedidb.org/v1/servers?software=$slug&limit=40"
        repeat(pages) {
            val r = runCatching { get(url ?: return@repeat) }.getOrNull() ?: return@repeat
            r["data"].list.forEach {
                val host = it["domain"].str ?: return@forEach
                out += ServerInfo(n, host, host, it["description"].str.orEmpty(), it["stats"]["user_count"].int, it["open_registration"].bool, false,
                    it["banner_url"].str, software = it["software"]["name"].str)
            }
            url = r["links"]["next"].str
        }
        return out
    }

    fun directory(n: Network): List<ServerInfo> = when (n) {
        Network.Mastodon -> get("https://api.joinmastodon.org/servers").list.map {
            ServerInfo(n, it["domain"].str.orEmpty(), it["domain"].str.orEmpty(), it["description"].str.orEmpty().trim(), it["total_users"].int, true,
                it["approval_required"].bool, it["proxied_thumbnail"].str, it["languages"].list.mapNotNull { l -> l.str })
        }
        Network.Pixelfed -> get("https://pixelfed.org/api/v1/servers/all.json?scope=All&country=all&language=all")["data"].list.map {
            ServerInfo(n, it["domain"].str.orEmpty(), it["domain"].str.orEmpty(), it["short_description"].str.orEmpty(), it["stats"]["user_count"].int,
                it["open_registration"].bool, it["registration_approval_required"].bool, it["header_image"].str, it["languages"].list.mapNotNull { l -> l.str })
        }.sortedByDescending { it.users ?: 0 }
        // Misskey itself plus its forks (Sharkey, Iceshrimp, CherryPick, ...), which all speak Misskey's API.
        Network.Misskey -> (misskeyDirectory() + misskeyForks.flatMap { (slug, pages) -> forkServers(slug, pages) })
            .distinctBy { it.domain }.sortedByDescending { it.users ?: 0 }
        Network.Lemmy -> get("https://data.lemmyverse.net/data/instance.full.json").list
            .filterNot { it["isSuspicious"].bool }
            .sortedByDescending { it["score"].float ?: 0f }
            .take(150)
            .map {
                // reg_mode follows Lemmy's RegistrationMode enum: 0 Closed, 1 RequireApplication, 2 Open.
                val mode = it["reg_mode"].int
                ServerInfo(n, it["baseurl"].str.orEmpty(), it["name"].str ?: it["baseurl"].str.orEmpty(), it["desc"].str.orEmpty(), it["usage"]["users"]["total"].int,
                    mode != 0, mode == 1, it["banner"].str ?: it["icon"].str, it["langs"].list.mapNotNull { l -> l.str }.filter { l -> l != "all" && l != "und" })
            }
        Network.PeerTube -> get("https://instances.joinpeertube.org/api/v1/instances?start=0&count=150&sort=-totalUsers&healthy=true")["data"].list.map {
            ServerInfo(n, it["host"].str.orEmpty(), it["name"].str ?: it["host"].str.orEmpty(), it["shortDescription"].str.orEmpty(), it["totalUsers"].int,
                it["signupAllowed"].bool, it["signupRequiresApproval"].bool, it["banners"][0]["url"].str, it["languages"].list.mapNotNull { l -> l.str })
        }
        Network.Bluesky -> listOf(ServerInfo(n, "bsky.social", "Bluesky", "The main Bluesky server, run by Bluesky Social PBC. Accounts on other servers (PDSes) sign in the same way.", null, true))
        Network.Friendica -> forkServers("friendica", 5, n).sortedByDescending { it.users ?: 0 }
        Network.Hubzilla -> forkServers("hubzilla", 3, n).sortedByDescending { it.users ?: 0 }
        Network.Loops -> forkServers("loops", 2, n).sortedByDescending { it.users ?: 0 }
        Network.Private -> emptyList()
        Network.Nostr -> emptyList()
    }

    fun details(n: Network, host: String): ServerDetails {
        val h = "https://$host"
        return when (n) {
            Network.Hubzilla, Network.Loops -> {
                val info = get("$h/nodeinfo/2.0")
                ServerDetails(
                    ServerInfo(n, host, info["metadata"]["nodeName"].str ?: host, "", info["usage"]["users"]["total"].int, info["openRegistrations"].bool),
                    about = "", rules = emptyList(), admin = null, contact = null, version = info["software"]["version"].str,
                )
            }
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val v2 = runCatching { get("$h/api/v2/instance") }.getOrNull()
                if (v2 != null && v2["domain"] != null) ServerDetails(
                    ServerInfo(n, host, v2["title"].str ?: host, v2["description"].str.orEmpty(), v2["usage"]["users"]["active_month"].int,
                        v2["registrations"]["enabled"].bool, v2["registrations"]["approval_required"].bool, v2["thumbnail"]["url"].str, v2["languages"].list.mapNotNull { it.str }),
                    about = v2["description"].str.orEmpty(), rules = v2["rules"].list.mapNotNull { it["text"].str },
                    admin = v2["contact"]["account"]["acct"].str?.let { "@$it" }, contact = v2["contact"]["email"].str?.ifBlank { null }, version = v2["version"].str,
                ) else {
                    val v1 = get("$h/api/v1/instance")
                    ServerDetails(
                        ServerInfo(n, host, v1["title"].str ?: host, v1["short_description"].str.orEmpty(), v1["stats"]["user_count"].int,
                            v1["registrations"].bool, v1["approval_required"].bool, v1["thumbnail"].str),
                        about = v1["description"].str ?: v1["short_description"].str.orEmpty(), rules = v1["rules"].list.mapNotNull { it["text"].str },
                        admin = v1["contact_account"]["acct"].str?.let { "@$it" }, contact = v1["email"].str?.ifBlank { null }, version = v1["version"].str,
                    )
                }
            }
            Network.Misskey -> {
                val m = post("$h/api/meta", buildJsonObject { put("detail", true) })
                val users = runCatching { post("$h/api/stats", buildJsonObject {})["originalUsersCount"].int }.getOrNull()
                ServerDetails(
                    ServerInfo(n, host, m["name"].str ?: host, m["description"].str.orEmpty(), users, !m["disableRegistration"].bool, false, m["bannerUrl"].str),
                    about = m["description"].str.orEmpty(), rules = m["serverRules"].list.mapNotNull { it.str },
                    admin = m["maintainerName"].str, contact = m["maintainerEmail"].str, version = m["version"].str,
                    emailRequired = m["emailRequiredForSignup"].bool,
                )
            }
            Network.Lemmy -> {
                val s = get("$h/api/v3/site")
                val site = s["site_view"]["site"]
                val local = s["site_view"]["local_site"]
                val mode = local["registration_mode"].str
                ServerDetails(
                    ServerInfo(n, host, site["name"].str ?: host, site["description"].str.orEmpty(), s["site_view"]["counts"]["users"].int,
                        mode != "Closed", mode == "RequireApplication", site["banner"].str ?: site["icon"].str),
                    about = site["sidebar"].str ?: site["description"].str.orEmpty(), aboutFormat = TextFormat.Markdown,
                    rules = emptyList(),
                    admin = s["admins"].list.firstOrNull()?.let { "@${it["person"]["name"].str}@$host" },
                    contact = null, version = s["version"].str,
                    question = local["application_question"].str?.takeIf { mode == "RequireApplication" },
                    captcha = local["captcha_enabled"].bool,
                    emailRequired = local["require_email_verification"].bool,
                )
            }
            Network.PeerTube -> {
                val about = get("$h/api/v1/config/about")["instance"]
                val config = get("$h/api/v1/config")
                val users = runCatching { get("$h/api/v1/server/stats")["totalUsers"].int }.getOrNull()
                ServerDetails(
                    ServerInfo(n, host, about["name"].str ?: host, about["shortDescription"].str.orEmpty(), users,
                        config["signup"]["allowed"].bool, config["signup"]["requiresApproval"].bool),
                    about = about["description"].str ?: about["shortDescription"].str.orEmpty(), aboutFormat = TextFormat.Markdown,
                    rules = listOfNotNull(about["terms"].str?.let { plainMarkdown(it) }?.ifBlank { null }),
                    admin = about["maintenanceLifetime"].str, contact = null, version = config["serverVersion"].str,
                    emailRequired = config["signup"]["requiresEmailVerification"].bool,
                )
            }
            Network.Bluesky -> ServerDetails(directory(n).first(), "Bluesky is one network across many servers. bsky.social is run by Bluesky Social PBC.", TextFormat.Plain, emptyList(), null, null, null)
            Network.Private -> error("Private networks are added by their address.")
            Network.Nostr -> error("Nostr has relays, not servers.")
        }
    }

    /** The server's own sign-up page, for networks whose sign-up needs a browser (captchas, email checks). */
    fun signUpPage(n: Network, host: String): String = when (n) {
        Network.Mastodon -> "https://$host/auth/sign_up"
        Network.Pixelfed, Network.Friendica, Network.Hubzilla -> "https://$host/register"
        Network.Misskey -> "https://$host/"
        Network.Bluesky -> "https://bsky.app/"
        Network.Lemmy -> "https://$host/signup"
        Network.PeerTube -> "https://$host/signup"
        Network.Loops -> "https://$host/register"
        Network.Private -> error("Private networks are joined by their address.")
        Network.Nostr -> error("Nostr accounts are created on the device.")
    }

    /** Networks whose sign-up runs inside Alo-ha. */
    fun nativeSignUp(n: Network) = n in setOf(Network.Lemmy, Network.PeerTube, Network.Nostr)

    fun lemmyCaptcha(host: String): Captcha? = get("https://$host/api/v3/user/get_captcha")["ok"]?.let {
        Captcha(it["uuid"].str.orEmpty(), base64Decode(it["png"].str.orEmpty()))
    }

    fun signUpLemmy(host: String, user: String, password: String, email: String, answer: String, captcha: Captcha?, captchaAnswer: String): SignUpResult {
        val r = post("https://$host/api/v3/user/register", buildJsonObject {
            put("username", user.trim()); put("password", password); put("password_verify", password); put("show_nsfw", false)
            if (email.isNotBlank()) put("email", email.trim())
            if (answer.isNotBlank()) put("answer", answer.trim())
            captcha?.let { put("captcha_uuid", it.uuid); put("captcha_answer", captchaAnswer.trim()) }
        })
        r["jwt"].str?.let { return SignUpResult.SignedIn(Account(Network.Lemmy, host, "@${user.trim()}@$host", it)) }
        return SignUpResult.Pending(
            when {
                r["registration_created"].bool -> "$host will review your application. Sign in once it's approved."
                r["verify_email_sent"].bool -> "Check your email to confirm the account, then sign in."
                else -> "Account created. Sign in to ${Brand.NAME}."
            },
        )
    }

    fun signUpPeerTube(host: String, user: String, password: String, email: String, reason: String): SignUpResult {
        val signup = get("https://$host/api/v1/config")["signup"]
        val body = buildJsonObject {
            put("username", user.trim()); put("password", password); put("email", email.trim()); put("displayName", user.trim())
            if (signup["requiresApproval"].bool) put("registrationReason", reason.ifBlank { "Joining to watch and comment." })
        }
        if (signup["requiresApproval"].bool) {
            post("https://$host/api/v1/users/registrations/request", body)
            return SignUpResult.Pending("$host will review your request. Sign in once it's approved.")
        }
        post("https://$host/api/v1/users/register", body)
        if (signup["requiresEmailVerification"].bool) return SignUpResult.Pending("Check your email to confirm the account, then sign in.")
        return SignUpResult.SignedIn(Sources.signInPeerTube(host, user, password))
    }

    /** A brand-new Nostr identity: a key made on this device, plus a profile so others see a name. */
    suspend fun createNostr(name: String, about: String): Account {
        val secret = NostrSign.newSecret()
        val content = buildJsonObject { put("name", name.trim()); put("display_name", name.trim()); if (about.isNotBlank()) put("about", about.trim()) }.toString()
        NostrSign.publish(NostrSign.event(secret, 0, content))
        return Account(Network.Nostr, "relays", name.trim(), NostrSign.pubkey(secret), secret = secret)
    }

}

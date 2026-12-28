package app.marumaru.features

import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.net.RequestBody
import app.marumaru.net.Request
import app.marumaru.platform.Url
import app.marumaru.platform.secureRandom
import app.marumaru.platform.sha256
import kotlin.io.encoding.Base64
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.Network
import app.marumaru.model.PendingAuth
import app.marumaru.model.signInRedirect
import app.marumaru.model.cleanHost
import app.marumaru.networks.private.networkName
import app.marumaru.model.newState
import app.marumaru.model.nostrPubkeyHex
import app.marumaru.model.nostrSecretHex
import app.marumaru.model.publicNetworks
import app.marumaru.net.HttpError
import app.marumaru.net.Job
import app.marumaru.net.Page
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.call
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.job
import app.marumaru.net.json
import app.marumaru.net.jsonList
import app.marumaru.net.list
import app.marumaru.net.nostrQuery
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.normalizedServer
import app.marumaru.net.str
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrProfiles
import app.marumaru.networks.private.PrivateNet
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put


/** Feeds and sign-in. Everything here blocks; callers run it on Dispatchers.IO. */
object Sources {

    /** Invalid or outdated private network descriptions must not supply scheduling keys. */
    internal fun feedHost(account: Account): String? = when (account.network) {
        Network.Nostr -> null // relay fan-out
        Network.Private -> {
            val base = runCatching { PrivateNet.base(PrivateNet.of(account), account.host) }.getOrNull()
            base?.takeIf { it.startsWith("https://") }?.removePrefix("https://")
                ?.substringBefore('/')?.substringBefore('?')?.substringBefore('#')
                ?.let(::normalizedServer)?.ifEmpty { null }
        }
        else -> account.host
    }

    /** Following: each signed-in account's home timeline. */
    fun following(accounts: List<Account>, onRefreshed: (Account) -> Unit): List<Job> =
        accounts.map { a ->
            job("${networkName(a.network, a.host)} (${a.handle})", feedHost(a),
                "following", "following:${a.key}",
                newer = when (a.network) {
                    Network.Mastodon, Network.Misskey -> { since -> home(a, onRefreshed, null, since) }
                    else -> null
                },
            ) { cursor -> home(a, onRefreshed, cursor) }
        }

    /** All: public posts from every network, from your own server where you have one. */
    fun all(accounts: List<Account>, renewed: Renewed = {}): List<Job> = publicNetworks.map { n ->
        val a = accounts.firstOrNull { it.network == n }
        val host = when (n) {
            Network.Nostr, Network.Hubzilla, Network.Private -> null
            Network.Bluesky -> a?.host ?: "public.api.bsky.app"
            else -> a?.host ?: Browse.host(n)
        }
        job(n.label, host, "public", "public:${n.name}:$host:${a?.key}") { cursor ->
            public(n, a, cursor, renewed, server = host)
        }
    }

    private const val TL = "tl:"

    /** A timeline page whose cursor keeps the "tl:" prefix; a server that won't share its timeline just ends the feed. */
    private suspend fun timeline(first: Boolean = false, load: suspend () -> Page): Page =
        // After trends it just ends the list; as the first page, the reason (sign-in needed, say) is passed on.
        runCatching { load() }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException || first || it !is HttpError || it.code !in listOf(401, 403, 404)) throw it
            Page(emptyList(), null)
        }
            .let { p -> p.copy(next = p.next?.let { TL + it }) }

    /** Bluesky's API as [a] when signed in (so results carry your likes and follows), else the public AppView. */
    fun <T> bsky(a: Account?, renewed: Renewed, block: (base: String, token: String?) -> T): T =
        if (a == null) block("https://public.api.bsky.app", null) else authed(a, renewed) { t -> block("https://${a.host}", t) }

    /** One page of [n]'s public "popular" feed; Discover's Popular posts page through the same source. */
    suspend fun public(n: Network, a: Account?, cursor: String?, renewed: Renewed = {}, server: String? = null): Page = when (n) {
        Network.Bluesky -> bsky(a, renewed) { base, t -> Paged.bluesky(base, "app.bsky.feed.getFeed?feed=at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot&limit=30", t, a?.key, cursor) }
        // Trending lists are short (a few dozen posts). When one runs out, the feed carries on with everything the
        // server sees from across the fediverse (its federated timeline): the cursor switches to "tl:<timeline cursor>".
        Network.Mastodon, Network.Friendica -> (a?.host ?: server ?: Browse.host(n)).let { h ->
            if (cursor?.startsWith(TL) == true) timeline { Paged.mastodon(n, h, "/api/v1/timelines/public?limit=30", a?.token, a?.key, cursor.removePrefix(TL).ifEmpty { null }) }
            else Paged.mastodonOffset(n, h, "/api/v1/trends/statuses?limit=30", a?.token, a?.key, cursor).let { p -> if (p.posts.isEmpty()) timeline(first = cursor == null) { Paged.mastodon(n, h, "/api/v1/timelines/public?limit=30", a?.token, a?.key, null) } else p }
        }
        Network.Pixelfed -> (a?.host ?: server ?: Browse.host(n)).let { h ->
            if (cursor == null) {
                val list = get("https://$h/api/pixelfed/v2/discover/posts/trending?range=daily", a?.token).list
                Page(list.map { mastodonPost(n, h, it, a?.key) }, TL)
            } else {
                timeline { Paged.mastodon(n, h, "/api/v1/timelines/public?remote=true&limit=30", a?.token, a?.key, cursor.removePrefix(TL).ifEmpty { null }) }
            }
        }
        Network.Misskey -> (a?.host ?: server ?: Browse.host(n)).let { h ->
            val body = buildJsonObject { put("limit", 30); a?.let { put("i", it.token) } }
            if (cursor?.startsWith(TL) == true) timeline { Paged.misskey(h, "notes/global-timeline", body, a?.key, cursor.removePrefix(TL).ifEmpty { null }) }
            else Paged.misskey(h, "notes/featured", body, a?.key, cursor).let { p ->
                // Featured notes stop early (or repeat); then switch to the global timeline (the whole fediverse as this server sees it).
                if (p.posts.isEmpty() || p.next == null || p.next == cursor) p.copy(next = TL) else p
            }
        }
        Network.Lemmy -> Paged.lemmy(a?.host ?: server ?: Browse.host(n), "sort=Hot&type_=All", a?.token, a?.key, cursor)
        Network.PeerTube -> Paged.peertube(a?.host ?: server ?: Browse.host(n), "videos?sort=-trending", null, a?.key, cursor)
        Network.Loops -> Loops.public(a?.host ?: server ?: Browse.host(n), a, cursor)
        Network.Hubzilla -> Groups.hubzillaPublic(cursor)
        Network.Private -> Page(emptyList(), null)
        Network.Nostr -> Paged.nostr("""{"kinds":[1],"limit":80}""", null, skipBots = true, cursor)
    }

    private suspend fun home(a: Account, onRefreshed: (Account) -> Unit, cursor: String?, since: String? = null): Page {
        val reader = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
        return when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> Paged.mastodon(a.network, a.host, "/api/v1/timelines/home?limit=30", a.token, a.key, cursor, since, reader)
            Network.Misskey -> Paged.misskey(a.host, "notes/timeline", buildJsonObject { put("i", a.token); put("limit", 30) }, a.key, cursor, since, reader)
            Network.Lemmy -> Paged.lemmy(a.host, "type_=Subscribed&sort=New", a.token, a.key, cursor, reader)
            Network.Bluesky -> authed(a, onRefreshed) { t ->
                // Like Bluesky's own Following feed: a reply shows only when you follow who it answers (or it's to you, or a self-thread).
                Paged.bluesky("https://${a.host}", "app.bsky.feed.getTimeline?limit=30", t, a.key, cursor, reader) { item ->
                    val parent = item["reply"]["parent"]["author"] ?: return@bluesky true
                    val did = parent["did"].str
                    did == a.extra || did == item["post"]["author"]["did"].str || parent["viewer"]["following"] != null
                }
            }
            Network.PeerTube -> authed(a, onRefreshed) { t -> Paged.peertube(a.host, "users/me/subscriptions/videos?sort=-publishedAt", t, a.key, cursor, reader) }
            Network.Loops -> authed(a, onRefreshed) { t -> Loops.following(a.copy(token = t), cursor, reader) }
            Network.Hubzilla -> Hubzilla.home(a, cursor, reader)
            Network.Private -> PrivateNet.feed(a, cursor, reader)
            Network.Nostr -> {
                val follows = nostrFollows(a.token)
                if (follows.isEmpty()) error("Couldn't find who this key follows on your relays. Follow someone, or add the relays you use in Settings.")
                // shortcut: newest 250 follows only, to keep the relay filter small; page through the rest later.
                Paged.nostr("""{"kinds":[1],"authors":${jsonList(follows.take(250))},"limit":50}""", a.key, skipBots = false, cursor)
            }
        }
    }

    suspend fun nostrFollows(pubkey: String): List<String> =
        nostrQuery("""{"kinds":[3],"authors":["$pubkey"],"limit":1}""")
            .maxByOrNull { it["created_at"].str?.toLongOrNull() ?: 0 }
            ?.let { e -> e["tags"].list.filter { it[0].str == "p" }.mapNotNull { it[1].str }.filter { nostrPubkeyHex(it) != null } }
            .orEmpty()

    /**
     * Runs [block] with the account's token. Bluesky and PeerTube tokens expire, so on an expiry
     * error the token is renewed once and [onRefreshed] gets the updated account to persist.
     * A pending post can lose its author while either request is waiting for a response.
     */
    fun <T> authed(a: Account, onRefreshed: (Account) -> Unit, checkActive: () -> Unit = {}, block: (String) -> T): T {
        val renew: ((Account) -> Account)? = when (a.network) {
            Network.Bluesky -> ::refreshBluesky
            Network.PeerTube -> ::refreshPeerTube
            Network.Loops -> ::refreshLoops
            else -> null
        }
        return try {
            block(a.token)
        } catch (e: HttpError) {
            val expired = e.code == 401 || (e.code == 400 && "Expired" in e.body)
            if (!expired || renew == null || a.refresh == null) throw e
            checkActive()
            val renewed = renew(a)
            checkActive()
            onRefreshed(renewed)
            block(renewed.token)
        }
    }

    private fun refreshBluesky(a: Account): Account {
        val r = call(Request.Builder().url("https://${a.host}/xrpc/com.atproto.server.refreshSession").post(RequestBody.EMPTY), a.refresh)
        return a.copy(token = r["accessJwt"].str ?: error("Bluesky didn't renew the session. Sign in again."), refresh = r["refreshJwt"].str ?: a.refresh)
    }

    private fun refreshPeerTube(a: Account): Account {
        val (id, secret) = a.extra?.split('\n')?.takeIf { it.size == 2 } ?: error("Sign in to PeerTube again.")
        val t = postForm(
            "https://${a.host}/api/v1/users/token",
            "client_id" to id, "client_secret" to secret, "grant_type" to "refresh_token", "refresh_token" to a.refresh.orEmpty(),
        )
        return a.copy(token = t["access_token"].str ?: error("Sign in to PeerTube again."), refresh = t["refresh_token"].str ?: a.refresh)
    }

    private fun refreshLoops(a: Account): Account {
        val (id, secret) = a.extra?.split('\n')?.takeIf { it.size >= 2 } ?: error("Sign in to Loops again.")
        val t = postForm(
            "https://${a.host}/oauth/token",
            "client_id" to id, "client_secret" to secret, "grant_type" to "refresh_token", "refresh_token" to a.refresh.orEmpty(), "scope" to Loops.SCOPES,
        )
        return a.copy(token = t["access_token"].str ?: error("Sign in to Loops again."), refresh = t["refresh_token"].str ?: a.refresh)
    }

    // ================= sign-in =================

    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    internal fun pkceChallenge(verifier: String) = base64Url.encode(sha256(verifier.encodeToByteArray()))
    internal fun newVerifier() = base64Url.encode(secureRandom(32))

    /** Mastodon and Pixelfed: register this app on the server, then send the person to its authorize page. */
    fun mastodonAuthorizeUrl(n: Network, host: String, store: AccountStore): String {
        val redirect = signInRedirect()
        val app = postForm(
            "https://$host/api/v1/apps",
            "client_name" to Brand.NAME, "redirect_uris" to redirect, "scopes" to "read write follow",
        )
        val state = newState()
        val verifier = newVerifier()
        store.pending = PendingAuth(n, host, state, app["client_id"].str ?: error("$host didn't register the app."), app["client_secret"].str, verifier, redirect)
        return "https://$host/oauth/authorize?" + query(
            "client_id" to app["client_id"].str!!, "redirect_uri" to redirect, "response_type" to "code",
            "scope" to "read write follow", "state" to state,
            "code_challenge" to pkceChallenge(verifier), "code_challenge_method" to "S256",
        )
    }

    /** Loops: Laravel Passport OAuth. Apps register with a JSON list of redirect addresses. */
    fun loopsAuthorizeUrl(host: String, store: AccountStore): String {
        val redirect = signInRedirect()
        val app = post("https://$host/api/v1/apps", buildJsonObject {
            put("client_name", Brand.NAME)
            put("redirect_uris", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(redirect)) })
        })
        val state = newState()
        val verifier = newVerifier()
        store.pending = PendingAuth(Network.Loops, host, state, app["client_id"].str ?: error("$host didn't register the app."), app["client_secret"].str, verifier, redirect)
        return "https://$host/oauth/authorize?" + query(
            "client_id" to app["client_id"].str!!, "redirect_uri" to redirect, "response_type" to "code", "scope" to Loops.SCOPES, "state" to state,
            "code_challenge" to pkceChallenge(verifier), "code_challenge_method" to "S256",
        )
    }

    /** MiAuth sessions are bearer credentials. Never put one in an OS callback. */
    fun misskeyAuthorizeUrl(host: String, session: String): String {
        return "https://$host/miauth/$session?" + query(
            "name" to Brand.NAME,
            "permission" to listOf(
                "read:account", "write:account", "write:notes", "read:notifications", "write:reactions", "read:following", "write:following",
                "write:drive", "read:blocks", "write:blocks", "read:mutes", "write:mutes", "write:report-abuse", "read:favorites", "write:favorites",
                "write:votes", "read:chat", "write:chat", "read:messaging", "write:messaging", "read:channels",
            ).joinToString(","),
        )
    }

    fun finishMisskey(host: String, session: String): Account {
        val r = post("https://$host/api/miauth/$session/check", buildJsonObject {})
        require(r["ok"].bool) { "$host didn't approve the sign-in." }
        return Account(Network.Misskey, host, "@${r["user"]["username"].str}@$host",
            requireNotNull(r["token"].str), extra = r["user"]["id"].str)
    }

    /** Completes a browser sign-in from the redirect back into the app. */
    fun finishRedirect(uri: Url, p: PendingAuth): Account = when (p.network) {
        Network.Misskey -> error("Return to the app to finish signing in.")
        Network.Loops -> {
            uri.queryParameter("error")?.let { error(uri.queryParameter("error_description") ?: "Sign-in was cancelled.") }
            require(uri.queryParameter("state") == p.state) { "That sign-in link doesn't match. Start again." }
            val code = uri.queryParameter("code") ?: error("${p.host} didn't send a sign-in code.")
            val t = postForm(
                "https://${p.host}/oauth/token",
                "code_verifier" to requireNotNull(p.codeVerifier),
                "grant_type" to "authorization_code", "code" to code, "client_id" to p.clientId.orEmpty(),
                "client_secret" to p.clientSecret.orEmpty(), "redirect_uri" to p.redirectUri,
            )
            val token = t["access_token"].str ?: error("${p.host} didn't issue a token.")
            val me = Loops.me(p.host, token)
            // extra: client id and secret (to renew the token), then the account id.
            Account(Network.Loops, p.host, "@${me["username"].str}@${p.host}", token, t["refresh_token"].str, "${p.clientId}\n${p.clientSecret.orEmpty()}\n${me["id"].str}")
        }
        else -> {
            uri.queryParameter("error")?.let { error(uri.queryParameter("error_description") ?: "Sign-in was cancelled.") }
            require(uri.queryParameter("state") == p.state) { "That sign-in link doesn't match. Start again." }
            val code = uri.queryParameter("code") ?: error("${p.host} didn't send a sign-in code.")
            val t = postForm(
                "https://${p.host}/oauth/token",
                "code_verifier" to requireNotNull(p.codeVerifier),
                "grant_type" to "authorization_code", "code" to code, "client_id" to p.clientId.orEmpty(),
                "client_secret" to p.clientSecret.orEmpty(), "redirect_uri" to p.redirectUri, "scope" to "read write follow",
            )
            val token = t["access_token"].str ?: error("${p.host} didn't issue a token.")
            val me = get("https://${p.host}/api/v1/accounts/verify_credentials", token)
            Account(p.network, p.host, "@${me["username"].str}@${p.host}", token, extra = me["id"].str)
        }
    }

    /** Bluesky with an app password. Finds the account's own PDS so non-bsky.social accounts work too. */
    fun signInBluesky(identifier: String, password: String): Account {
        val id = identifier.trim().removePrefix("@")
        val did = when {
            id.startsWith("did:") -> id
            '@' in id -> null // an email address can't be resolved before sign-in
            else -> get("https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?handle=${enc(id)}")["did"].str
        }
        val doc = when {
            did == null -> null
            did.startsWith("did:plc:") -> get("https://plc.directory/$did")
            did.startsWith("did:web:") -> get("https://${did.removePrefix("did:web:")}/.well-known/did.json")
            else -> null
        }
        val pds = doc["service"].list.firstOrNull { it["id"].str == "#atproto_pds" }["serviceEndpoint"].str ?: "https://bsky.social"
        require(pds.startsWith("https://") && cleanHost(pds).isNotEmpty()) { "Invalid account server." }
        val s = post("${pds.trimEnd('/')}/xrpc/com.atproto.server.createSession", buildJsonObject { put("identifier", id); put("password", password) })
        return Account(
            Network.Bluesky, cleanHost(pds), "@${s["handle"].str}",
            token = s["accessJwt"].str ?: error("Bluesky didn't start a session."),
            refresh = s["refreshJwt"].str, extra = s["did"].str,
        )
    }

    /** Thrown when the account has two-factor sign-in; ask for the code and call again with it. */
    class NeedsCode : Exception("Enter the 6-digit code from your authenticator app.")

    fun signInLemmy(host: String, user: String, password: String, code: String? = null): Account {
        val r = try {
            post("https://$host/api/v3/user/login", buildJsonObject {
                put("username_or_email", user.trim()); put("password", password)
                code?.takeIf { it.isNotBlank() }?.let { put("totp_2fa_token", it.trim()) }
            })
        } catch (e: HttpError) {
            if ("missing_totp_token" in e.body) throw NeedsCode()
            throw e
        }
        val jwt = r["jwt"].str ?: error(if (r["verify_email_sent"].bool) "Confirm your email first." else "$host didn't sign you in.")
        return Account(Network.Lemmy, host, "@${user.trim().substringBefore('@')}@$host", jwt)
    }

    fun signInPeerTube(host: String, user: String, password: String): Account {
        val client = get("https://$host/api/v1/oauth-clients/local")
        val id = client["client_id"].str ?: error("$host doesn't allow app sign-in.")
        val secret = client["client_secret"].str.orEmpty()
        val t = postForm(
            "https://$host/api/v1/users/token",
            "client_id" to id, "client_secret" to secret, "grant_type" to "password", "username" to user.trim(), "password" to password,
        )
        val token = t["access_token"].str ?: error("$host didn't sign you in.")
        val me = get("https://$host/api/v1/users/me", token)
        return Account(Network.PeerTube, host, "@${me["username"].str}@$host", token, t["refresh_token"].str, "$id\n$secret")
    }

    /** Nostr from a private key (can post) or a public key (read-only). An nsec is told apart from an npub by its prefix. */
    suspend fun addNostr(input: String): Account {
        val secret = if (input.trim().startsWith("nsec")) nostrSecretHex(input) ?: error("That isn't a valid nsec.") else null
        val hex = secret?.let { NostrSign.pubkey(it) } ?: nostrPubkeyHex(input) ?: error("That isn't a valid npub, nsec or public key.")
        val profile = runCatching { nostrProfiles(listOf(hex))[hex] }.getOrNull()
        val name = profile["nip05"].str ?: profile["name"].str ?: "${input.trim().take(12)}…"
        return Account(Network.Nostr, "relays", name, hex, secret = secret)
    }
}

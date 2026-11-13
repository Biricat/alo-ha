package app.marumaru

import de.connect2x.trixnity.client.CryptoDriverModule
import de.connect2x.trixnity.client.MatrixClient
import de.connect2x.trixnity.client.MediaStoreModule
import de.connect2x.trixnity.client.RepositoriesModule
import de.connect2x.trixnity.client.create
import de.connect2x.trixnity.client.cryptodriver.vodozemac.vodozemac
import de.connect2x.trixnity.client.media.okio.okio
import de.connect2x.trixnity.client.room
import de.connect2x.trixnity.client.room.message.text
import de.connect2x.trixnity.client.store.TimelineEvent
import de.connect2x.trixnity.client.store.repository.room.room
import de.connect2x.trixnity.client.user
import de.connect2x.trixnity.client.notification
import de.connect2x.trixnity.clientserverapi.client.MatrixClientAuthProviderData
import de.connect2x.trixnity.clientserverapi.client.classicLoginWithPassword
import de.connect2x.trixnity.clientserverapi.client.oauth2.ApplicationType
import de.connect2x.trixnity.clientserverapi.client.oauth2.OAuth2AuthorizationCodeLoginFlow
import de.connect2x.trixnity.clientserverapi.client.oauth2.oAuth2AuthorizationCodeLogin
import de.connect2x.trixnity.clientserverapi.model.authentication.IdentifierType
import de.connect2x.trixnity.clientserverapi.model.authentication.oauth2.ResponseMode
import de.connect2x.trixnity.core.model.EventId
import de.connect2x.trixnity.core.model.RoomId
import de.connect2x.trixnity.core.model.UserId
import de.connect2x.trixnity.core.model.events.ClientEvent.RoomEvent
import de.connect2x.trixnity.core.model.events.m.room.Membership
import de.connect2x.trixnity.core.model.events.m.room.RoomMessageEventContent
import de.connect2x.trixnity.clientserverapi.model.push.SetPushRule
import de.connect2x.trixnity.core.model.events.m.IgnoredUserListEventContent
import de.connect2x.trixnity.core.model.push.PushCondition
import de.connect2x.trixnity.core.model.push.PushRuleKind
import io.ktor.http.Url
import io.ktor.http.formUrlEncode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toPath
import kotlin.time.Duration.Companion.seconds

/** Matrix's own values. */
object MatrixConfig {
    /** The app's public page, which Matrix sign-in services (OAuth) show and check redirects against. */
    const val CLIENT_URI = "https://2d2cat.gitlab.io/marumaru"
    /** Native-app redirects must use the client page's domain reversed (RFC 8252); declared in the manifest and Info.plist. */
    const val PHONE_REDIRECT = "io.gitlab.2d2cat:/auth"
    const val DEVICE_NAME = "MaruMaru"
    const val PAGE = 50L
    /** How long a message waits for its keys before showing as one that can't be decrypted. */
    val DECRYPT_WAIT = 3.seconds
    /** First sign-in: how long the inbox waits for the first sync before showing what has arrived. */
    val FIRST_SYNC_WAIT = 10.seconds
    const val APP_ID = "app.marumaru"
    /** UnifiedPush's own Matrix gateway, for push servers that don't speak Matrix themselves. */
    const val UP_GATEWAY = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"
    val SERVERS = listOf("matrix.org", "envs.net", "tchncs.de", "matrix.im", "converser.eu")
}

/**
 * Matrix: messages only (direct chats and rooms), through Trixnity. Trixnity's store is the source of truth for rooms,
 * messages, tokens and device keys; nothing is copied into MaruMaru's own tables, and tokens never pass through
 * [Session]. [Account.token] holds the Matrix user id.
 */
object MatrixNetwork : NetworkClient {
    override val federation get() = Federation.None
    override val timeline: Timeline? get() = null
    override val messages get() = MatrixMessages
    override val signIn get() = MatrixSignIn
    override val directory get() = MatrixDirectory
    override val moderation get() = MatrixModeration
    override val push get() = MatrixPush

    private val caps = Capabilities(reposts = false, likes = false, banner = false, uploadsImages = false)
    override fun capabilities(a: Account?) = caps

    override suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef = error("Matrix has no profiles to open.")

    override suspend fun forget(a: Account) = MatrixSessions.forget(a)

    override val verifiesDevices get() = true
    override suspend fun trust(a: Account, scope: kotlinx.coroutines.CoroutineScope) = MatrixTrust(MatrixSessions.client(a), scope).also { it.start() }

    /** Messages show in the inbox's conversations, not as notifications. */
    override suspend fun notifications(a: Account, older: Notice?) = emptyList<Notice>()
}

/** One Trixnity client per account, opened from its store on first use and kept syncing while the app runs. */
object MatrixSessions {
    private val clients = HashMap<String, MatrixClient>()
    private val lock = Mutex()

    private fun dir(key: String) = "${filesDir()}/matrix/" + key.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")

    // shortcut: the store relies on the app's private folder (sandboxed on Android and iOS); encrypting it with a key
    // from secure storage needs an encrypting SQLite driver for Room, to add with the spike's store check.
    private suspend fun open(key: String, auth: MatrixClientAuthProviderData?): MatrixClient = MatrixClient.create(
        repositoriesModule = RepositoriesModule.room(matrixDatabase("${dir(key)}/store.db")),
        mediaStoreModule = MediaStoreModule.okio("${dir(key)}/media".toPath()),
        cryptoDriverModule = CryptoDriverModule.vodozemac(),
        authProviderData = auth,
        coroutineContext = Dispatchers.Default,
    ).getOrThrow()

    /** [a]'s client, syncing. */
    suspend fun client(a: Account): MatrixClient = lock.withLock {
        clients[a.key] ?: open(a.key, null).also { c -> clients[a.key] = c; c.startSync() }
    }

    /** A new sign-in: the client for the new account, stored under its key. */
    suspend fun signedIn(host: String, auth: MatrixClientAuthProviderData): Account {
        // The user id is known only after the client has started, so it opens in a holding folder first.
        val pendingKey = "pending-" + newState()
        val c = open(pendingKey, auth)
        val user = c.userId.full
        val a = Account(Network.Matrix, host, user, user)
        c.closeSuspending()
        val from = dir(pendingKey)
        val to = dir(a.key)
        deleteFile(to)
        check(renameFile(from, to)) { "Couldn't keep the Matrix sign-in." }
        return a
    }

    /** Signs [a] out on the server and deletes its store (messages, keys and tokens). */
    suspend fun forget(a: Account) {
        val c = lock.withLock { clients.remove(a.key) } ?: runCatching { open(a.key, null) }.getOrNull()
        c?.let { runCatching { it.logout() }; runCatching { it.closeSuspending() } }
        deleteFile(dir(a.key))
    }
}

/** Sign-in through the server's own page (OAuth 2.0 with PKCE, as matrix.org uses), or a password where it has none. */
object MatrixSignIn : SignInPart {
    override val browser get() = true

    /** The homeserver behind a name like matrix.org, from its .well-known file. */
    suspend fun baseUrl(host: String): String =
        runCatching { Req("https://$host/.well-known/matrix/client").fetch(null)["m.homeserver"]["base_url"].str }.getOrNull()?.trimEnd('/') ?: "https://$host"

    private fun redirect() = if (REDIRECT_URI.startsWith("http://127.0.0.1")) REDIRECT_URI else MatrixConfig.PHONE_REDIRECT

    private fun flow(base: String, redirect: String, state: OAuth2AuthorizationCodeLoginFlow.AuthRequestData.State? = null) =
        MatrixClientAuthProviderData.oAuth2AuthorizationCodeLogin(
            baseUrl = Url(base), applicationType = ApplicationType.Native, clientUri = MatrixConfig.CLIENT_URI,
            redirectUri = redirect, responseMode = ResponseMode.Query, initialState = state,
        )

    override suspend fun authorizeUrl(host: String, store: PendingStore): String {
        val base = baseUrl(host)
        // Servers without a sign-in service take a password in the app instead.
        val oauth = runCatching { Req("$base/_matrix/client/v1/auth_metadata").fetch(null) }.isSuccess
        if (!oauth) throw Sources.NeedsPassword()
        val redirect = redirect()
        val request = flow(base, redirect).createAuthRequest().getOrThrow()
        store.pending = PendingAuth(Network.Matrix, host, request.state.state, request.state.clientId, request.state.codeVerifier, redirect)
        return request.url
    }

    override suspend fun finish(params: io.ktor.http.Parameters, p: PendingAuth): Account {
        val redirect = p.redirect ?: redirect()
        val state = OAuth2AuthorizationCodeLoginFlow.AuthRequestData.State(p.clientId!!, p.state, p.clientSecret!!)
        val callback = Url(redirect + "?" + params.entries().flatMap { (k, v) -> v.map { k to it } }.formUrlEncode())
        val auth = flow(baseUrl(p.host), redirect, state).onCallback(callback).getOrThrow()
        return MatrixSessions.signedIn(p.host, auth)
    }

    override suspend fun signIn(host: String, user: String, password: String, code: String?): Account {
        val auth = MatrixClientAuthProviderData.classicLoginWithPassword(
            baseUrl = Url(baseUrl(host)), identifier = IdentifierType.User(user.removePrefix("@").substringBefore(':')),
            password = password, initialDeviceDisplayName = MatrixConfig.DEVICE_NAME,
        ).getOrThrow()
        return MatrixSessions.signedIn(host, auth)
    }
}

/** Matrix has no server directory; these are big open homeservers to pick from, and any other can be typed. */
object MatrixDirectory : DirectoryPart {
    override val software = emptySet<String>()
    override fun defaultServer(lang: String) = MatrixConfig.SERVERS.first()
    override suspend fun servers() = MatrixConfig.SERVERS.map { ServerInfo(Network.Matrix, it, it, "") }
    override suspend fun details(host: String) = ServerDetails(ServerInfo(Network.Matrix, host, host, ""), "", rules = emptyList(), admin = null, contact = null, version = null)
    override fun signUpPage(host: String) = "https://$host"
}

/** Every room the account is in: direct chats show the other person, rooms their name. */
object MatrixMessages : MessagesPart {
    private fun person(userId: String, name: String?) = Person(network = Network.Matrix, id = userId, name = name?.ifBlank { null } ?: userId, handle = userId, avatar = null, host = userId.substringAfter(':'))

    private fun text(e: TimelineEvent): String? {
        val content = e.content ?: return null
        return (content.getOrNull() as? RoomMessageEventContent)?.body
    }

    override suspend fun conversations(a: Account, cursor: String?): Chunk<Conversation> {
        val c = MatrixSessions.client(a)
        // A new sign-in has nothing stored yet: wait for the first sync, briefly.
        if (c.room.getAll().first().isEmpty()) withTimeoutOrNull(MatrixConfig.FIRST_SYNC_WAIT) { c.initialSyncDone.first { it } }
        val rooms = c.room.getAll().first().values.mapNotNull { it.first() }.filter { it.membership == Membership.JOIN || it.membership == Membership.INVITE }
        val list = rooms.map { r ->
            val others = r.name?.heroes.orEmpty()
            val people = if (r.isDirect || r.name?.explicitName == null) others.map { u -> person(u.full, c.user.getById(r.roomId, u).first()?.name) }
                else listOf(Person(network = Network.Matrix, id = r.roomId.full, name = r.name?.explicitName.orEmpty(), handle = r.roomId.full, avatar = null, host = a.host))
            val last = r.lastRelevantEventId?.let { id ->
                withTimeoutOrNull(MatrixConfig.DECRYPT_WAIT) { c.room.getTimelineEvent(r.roomId, id) { decryptionTimeout = MatrixConfig.DECRYPT_WAIT }.first { it != null } }
            }
            Conversation(
                a.key, Network.Matrix, r.roomId.full, people.ifEmpty { listOf(person(r.roomId.full, null)) },
                last?.let(::text) ?: (if (r.encrypted) UserText.Str(Msg.EncryptedMessage).resolve() else ""),
                r.lastRelevantEventTimestamp ?: kotlin.time.Instant.fromEpochMilliseconds(0),
                c.notification.getCount(r.roomId).first() > 0 || r.membership == Membership.INVITE,
                if (r.encrypted) Privacy.Encrypted else Privacy.ServerReads,
                request = r.membership == Membership.INVITE,
                group = !r.isDirect,
            )
        }.sortedByDescending { it.at }
        // The names the iOS notification extension shows for pushes (it never opens the encrypted store).
        runCatching { keyValues("matrixrooms").edit { putString(a.key, json.encodeToString(list.associate { it.ref to it.people.joinToString { p -> p.name } })) } }
        // Every room is in the local store at once, so there is no further page.
        return Chunk(list, null)
    }

    override suspend fun messages(a: Account, c: Conversation, cursor: String?): Chunk<Message> {
        val client = MatrixSessions.client(a)
        val room = RoomId(c.ref)
        val start = cursor?.let(::EventId) ?: client.room.getById(room).first()?.lastEventId ?: return Chunk(emptyList(), null)
        val events = client.room.getTimelineEvents(room, start) {
            maxSize = MatrixConfig.PAGE
            fetchSize = MatrixConfig.PAGE
            decryptionTimeout = MatrixConfig.DECRYPT_WAIT
        }.take(MatrixConfig.PAGE.toInt() + 1).toList().map { it.first() }.let { if (cursor != null) it.drop(1) else it }
        val me = a.token
        val msgs = events.filter { it.event is RoomEvent.MessageEvent<*> }.map { e ->
            Message(e.event.id.full, e.event.sender.full == me, text(e) ?: UserText.Str(Msg.CouldntDecrypt).resolve(), kotlin.time.Instant.fromEpochMilliseconds(e.event.originTimestamp), from = e.event.sender.full)
        }.sortedBy { it.at }
        val oldest = events.lastOrNull()
        return Chunk(msgs, oldest?.takeIf { events.size >= MatrixConfig.PAGE && it.previousEventId != null }?.event?.id?.full)
    }

    override suspend fun markRead(a: Account, c: Conversation) {
        val client = MatrixSessions.client(a)
        val last = client.room.getById(RoomId(c.ref)).first()?.lastEventId ?: return
        client.api.room.setReadMarkers(RoomId(c.ref), fullyRead = last, read = last)
    }

    override suspend fun send(a: Account, c: Conversation, text: String) {
        val client = MatrixSessions.client(a)
        val room = if (c.ref.startsWith("!")) RoomId(c.ref) else directRoom(client, UserId(c.ref))
        client.room.sendMessage(room) { text(text) }
    }

    /** The direct chat with [user], or a new encrypted one. */
    private suspend fun directRoom(client: MatrixClient, user: UserId): RoomId =
        client.room.getAll().first().values.mapNotNull { it.first() }.firstOrNull { r -> r.isDirect && r.name?.heroes == listOf(user) }?.roomId
            ?: client.api.room.createRoom(
                invite = setOf(user), isDirect = true,
                preset = de.connect2x.trixnity.clientserverapi.model.room.CreateRoom.Request.Preset.TRUSTED_PRIVATE,
                initialState = listOf(de.connect2x.trixnity.core.model.events.InitialStateEvent(de.connect2x.trixnity.core.model.events.m.room.EncryptionEventContent(), "")),
            ).getOrThrow()

    override val liveEveryMs get() = 2_000L

    override val requests get() = true

    /** Invites are message requests: accepting joins the room (a direct one is marked direct by Trixnity), declining leaves it. */
    override suspend fun answerRequest(a: Account, c: Conversation, accept: Boolean) {
        val api = MatrixSessions.client(a).api.room
        if (accept) api.joinRoom(RoomId(c.ref)).getOrThrow() else api.leaveRoom(RoomId(c.ref)).getOrThrow()
    }

    override val canLeave get() = true
    override suspend fun leave(a: Account, c: Conversation) {
        val client = MatrixSessions.client(a)
        client.api.room.leaveRoom(RoomId(c.ref)).getOrThrow()
        client.room.forgetRoom(RoomId(c.ref), force = true)
    }

    override val startsByAddress get() = true

    /** One person and no name: their direct chat (an existing one, or a new encrypted one). Otherwise a new encrypted room. */
    override suspend fun startWith(a: Account, people: List<String>, name: String?): Conversation {
        val client = MatrixSessions.client(a)
        val ids = people.map { id -> UserId(id.trim().let { if (it.startsWith("@")) it else "@$it" }.let { if (':' in it) it else "$it:${a.host}" }) }
        require(ids.isNotEmpty())
        if (ids.size == 1 && name.isNullOrBlank()) {
            val p = person(ids[0].full, null)
            return Conversation(a.key, Network.Matrix, directRoom(client, ids[0]).full, listOf(p), "", kotlin.time.Clock.System.now(), false, Privacy.Encrypted)
        }
        val room = client.api.room.createRoom(
            name = name?.ifBlank { null }, invite = ids.toSet(),
            preset = de.connect2x.trixnity.clientserverapi.model.room.CreateRoom.Request.Preset.PRIVATE,
            initialState = listOf(de.connect2x.trixnity.core.model.events.InitialStateEvent(de.connect2x.trixnity.core.model.events.m.room.EncryptionEventContent(), "")),
        ).getOrThrow()
        val people2 = name?.ifBlank { null }?.let { listOf(Person(network = Network.Matrix, id = room.full, name = it, handle = room.full, avatar = null, host = a.host)) }
            ?: ids.map { person(it.full, null) }
        return Conversation(a.key, Network.Matrix, room.full, people2, "", kotlin.time.Clock.System.now(), false, Privacy.Encrypted, group = true)
    }

    override suspend fun start(a: Account, person: Person): Conversation {
        val client = MatrixSessions.client(a)
        val room = directRoom(client, UserId(person.id))
        return Conversation(a.key, Network.Matrix, room.full, listOf(person), "", kotlin.time.Clock.System.now(), false, Privacy.Encrypted)
    }
}

/**
 * Blocks: people go into the account's ignore list (the server then sends nothing from them, on every device); a
 * blocked server is hidden here and written to the account as a push rule that silences it, so no push arrives from
 * it either. That rule (id [RULE_PREFIX] + server) is the only one the app writes, and it never touches others.
 */
object MatrixModeration : ModerationPart {
    const val RULE_PREFIX = "app.marumaru.block."
    override val canMute get() = false
    override val canBlockServer get() = true
    override fun canReport(post: Boolean) = !post

    private suspend fun ignored(c: MatrixClient): Map<UserId, kotlinx.serialization.json.JsonObject> =
        c.user.getAccountData(IgnoredUserListEventContent::class).first()?.ignoredUsers.orEmpty()

    override suspend fun block(a: Account, x: Target, on: Boolean) {
        val c = MatrixSessions.client(a)
        val user = UserId(x.authorId.ifBlank { x.handle })
        val now = ignored(c)
        val next = if (on) now + (user to kotlinx.serialization.json.JsonObject(emptyMap())) else now - user
        c.api.user.setAccountData(IgnoredUserListEventContent(next), c.userId).getOrThrow()
    }

    override suspend fun mute(a: Account, x: Target, on: Boolean) = block(a, x, on)

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        MatrixSessions.client(a).api.user.reportUser(UserId(x.authorId.ifBlank { x.handle }), comment.ifBlank { reason.name }).getOrThrow()
    }

    override suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        val c = MatrixSessions.client(a)
        val id = RULE_PREFIX + domain
        if (on) c.api.push.setPushRule(
            "global", PushRuleKind.OVERRIDE, id,
            SetPushRule.Request(actions = emptySet(), conditions = setOf(PushCondition.EventMatch("sender", "*:$domain"))),
        ).getOrThrow()
        else c.api.push.deletePushRule("global", PushRuleKind.OVERRIDE, id).getOrThrow()
    }

    private suspend fun blockedServers(c: MatrixClient) =
        c.api.push.getPushRules().getOrThrow().global.override.orEmpty().map { it.ruleId }.filter { it.startsWith(RULE_PREFIX) }.map { it.removePrefix(RULE_PREFIX) }

    override suspend fun synced(a: Account): AccountBlocks {
        val c = MatrixSessions.client(a)
        return AccountBlocks(people = ignored(c).keys.mapTo(HashSet()) { it.full.lowercase() }, servers = blockedServers(c).toSet())
    }

    override suspend fun blocks(a: Account): List<BlockEntry> {
        val c = MatrixSessions.client(a)
        return ignored(c).keys.map { u -> BlockEntry(BlockKind.Blocked, u.full, u.full) { block(a, Target(Network.Matrix, a.host, u.full, u.full, u.full), false) } } +
            blockedServers(c).map { d -> BlockEntry(BlockKind.Server, d, d) { blockServer(a, d, false) } }
    }
}

/**
 * Matrix pushes through an HTTP pusher: the homeserver posts to a Matrix push gateway, which forwards to the endpoint.
 * Payloads carry only event ids, so a push wakes the check and nothing more; the account's token never leaves the app.
 */
object MatrixPush : PushPart {
    /** The endpoint's own server, where it speaks Matrix (ntfy does); UnifiedPush's gateway otherwise. */
    private suspend fun gateway(endpoint: String): String {
        val own = Url(endpoint).let { "${it.protocol.name}://${it.host}${if (it.port != it.protocol.defaultPort) ":${it.port}" else ""}/_matrix/push/v1/notify" }
        val ok = runCatching { Req(own).fetch(null)["unifiedpush"]["gateway"].str == "matrix" }.getOrDefault(false)
        return if (ok) own else MatrixConfig.UP_GATEWAY
    }

    override suspend fun subscribe(a: Account, endpoint: String, keys: PushKeys) {
        val client = MatrixSessions.client(a)
        client.api.push.setPushers(
            de.connect2x.trixnity.clientserverapi.model.push.SetPushers.Request.Set(
                appId = MatrixConfig.APP_ID, pushkey = endpoint, kind = "http", appDisplayName = MatrixConfig.DEVICE_NAME,
                deviceDisplayName = MatrixConfig.DEVICE_NAME, lang = deviceLanguage(),
                data = de.connect2x.trixnity.clientserverapi.model.push.PusherData(format = "event_id_only", url = gateway(endpoint)),
            ),
        ).getOrThrow()
    }

    override suspend fun unsubscribe(a: Account, endpoint: String) {
        MatrixSessions.client(a).api.push.setPushers(
            de.connect2x.trixnity.clientserverapi.model.push.SetPushers.Request.Remove(appId = MatrixConfig.APP_ID, pushkey = endpoint),
        ).getOrThrow()
    }
}

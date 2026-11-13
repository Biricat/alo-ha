package app.marumaru

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

/**
 * Push on iPhone: the app registers its APNs token with the relay ([AppConfig.PUSH_RELAY]) and subscribes each account
 * that can push to its own relay address; the Notification Service Extension, woken with an account's id, runs that
 * account's usual check ([InboxCheck]) and shows what's new. Nothing is read from the push itself.
 */
object IosPush {
    /** Web Push keys from CryptoKit (Swift): [p256dh, auth], base64url. */
    interface Keys { fun makeKeys(): List<String> }

    @kotlin.concurrent.Volatile private var keys: Keys? = null
    fun install(k: Keys) { keys = k }

    private val prefs by lazy { keyValues("iospush") }

    val enabled get() = AppConfig.PUSH_RELAY.isNotEmpty()

    // shortcut: the extension has no string resources (they live in the UI module); English until they move to core.
    private const val NEW_MESSAGE = "New message"

    /** An account's id in relay addresses: short, and not its name. */
    fun tag(accountKey: String) = Base64.UrlSafe.encode(sha256(accountKey.encodeToByteArray())).take(22).trimEnd('=')

    /** Called with the APNs device token; registers with the relay when the token is new, then subscribes [accounts]. */
    suspend fun deviceToken(hex: String, accounts: List<Account>) {
        if (!enabled) return
        if (prefs.getString("token", null) != hex || prefs.getString("device", null) == null) {
            val device = Req("${AppConfig.PUSH_RELAY}/register").post(jsonBody(buildJsonObject { put("token", hex) })).fetch(null)["device"].str ?: return
            prefs.edit { putString("token", hex); putString("device", device); putStringSet("subscribed", emptySet()) }
        }
        subscribe(accounts)
    }

    /** Subscribes accounts not yet subscribed; an older sign-in without push permission keeps its timed check. */
    suspend fun subscribe(accounts: List<Account>) {
        val device = prefs.getString("device", null) ?: return
        val done = prefs.getStringSet("subscribed", emptySet()).orEmpty().toMutableSet()
        for (a in accounts) {
            val push = a.network.client.push ?: continue
            if (a.key in done || !a.network.client.capabilities(a).canWrite) continue
            val k = keys?.makeKeys() ?: return
            runCatching { push.subscribe(a, "${AppConfig.PUSH_RELAY}/push/$device/${tag(a.key)}", PushKeys(k[0], k[1])) }.onSuccess { done += a.key }
        }
        prefs.edit { putStringSet("subscribed", done) }
    }

    /** [deviceToken] for the accounts saved on this iPhone (what the app delegate calls). */
    suspend fun deviceTokenForSavedAccounts(hex: String) {
        if (Session.store == null) Session.store = AccountStore(IosAccountVault())
        deviceToken(hex, Session.store!!.accounts.value)
    }

    /**
     * Saves the accounts again once, so they move into the keychain group the notification extension shares (items
     * go to the first group in the app's keychain-access-groups).
     */
    fun shareAccounts() {
        if (prefs.getBoolean("shared", false)) return
        val v = IosAccountVault()
        val saved = v.readAccounts() ?: return
        // A failed write (keychain unavailable) leaves the flag unset to try again next launch.
        if (runCatching { v.writeAccounts(saved) }.isSuccess) prefs.edit { putBoolean("shared", true) }
    }

    /** What the extension shows for a wake-up for [tag]: a title and text, or null when there's nothing new to show. */
    suspend fun check(tag: String, room: String? = null): List<String>? {
        if (Session.store == null) Session.store = AccountStore(IosAccountVault())
        val a = Session.store!!.accounts.value.firstOrNull { tag(it.key) == tag } ?: return null
        // Matrix: named from the app's own list of rooms; the encrypted store and its keys are never opened here.
        if (room != null) {
            val names = keyValues("matrixrooms").getString(a.key, null)?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
            return listOf(names?.get(room) ?: networkName(a.network, a.host), NEW_MESSAGE)
        }
        val n = InboxCheck.fresh(a).firstOrNull() ?: return null
        return listOf(n.who?.name ?: a.network.label, n.text.ifBlank { a.handle })
    }
}

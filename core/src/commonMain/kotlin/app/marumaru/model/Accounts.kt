package app.marumaru.model

import app.marumaru.config.Brand
import app.marumaru.platform.keyValues
import app.marumaru.features.Discover
import app.marumaru.features.Lists
import app.marumaru.features.Social
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.platform.Url
import app.marumaru.platform.handlesVerifiedLink
import app.marumaru.platform.isIos
import app.marumaru.platform.parseUrl
import app.marumaru.platform.Vault
import app.marumaru.platform.VaultPurpose
import app.marumaru.platform.withAccountLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One signed-in account. [token] is the bearer token (or the hex pubkey for read-only Nostr).
 * [refresh] and [extra] hold whatever the network needs to renew it (Bluesky refresh JWT, PeerTube client credentials).
 */
@Serializable
data class Account(
    val network: Network,
    val host: String,
    val handle: String,
    val token: String,
    val refresh: String? = null,
    val extra: String? = null,
    /** Nostr: the private key (hex) when you imported or created one here; null for read-only. */
    val secret: String? = null,
    /** Used for actions on posts that didn't come through a specific account (Discover, All). */
    val preferred: Boolean = false,
) {
    val key get() = "${network.name}:$host:$handle"
}

/** A browser sign-in waiting for its redirect. Saved to disk because Android may kill the app while the browser is open. */
@Serializable
data class PendingAuth(
    val network: Network,
    val host: String,
    val state: String,
    val clientId: String? = null,
    val clientSecret: String? = null,
    val codeVerifier: String? = null,
    // Keep the registered address through browser handoff, process death and changes in link settings.
    val redirectUri: String = REDIRECT_URI,
)

internal fun PendingAuth.matchesRedirect(url: Url): Boolean =
    network != Network.Misskey && url.queryParameter("state") == state && when {
        redirectUri == REDIRECT_URI -> url.host == "auth" && (url.encodedPath.isEmpty() || url.encodedPath == "/")
        redirectUri == verifiedRedirect -> url.host == Brand.ANDROID_AUTH_HOST && url.encodedPath == "/auth/"
        else -> false
    }

const val REDIRECT_URI = "${Brand.SCHEME}://auth"
private val verifiedRedirect = Brand.ANDROID_AUTH_HOST.takeIf { !isIos && it.isNotEmpty() }?.let { "https://$it/auth/" }

internal fun signInRedirect(verified: (String) -> Boolean = ::handlesVerifiedLink): String =
    verifiedRedirect?.takeIf(verified) ?: REDIRECT_URI

fun parseAuthRedirect(uri: String): Url? {
    if ('#' in uri || uri.any { it.isISOControl() }) return null
    // Check the raw prefix before parsing. Other paths, user info, ports and subdomains are not registered.
    if (verifiedRedirect != null && uri.startsWith("$verifiedRedirect?")) return parseUrl(uri)
    if (!uri.startsWith(REDIRECT_URI)) return null
    val query = uri.substring(REDIRECT_URI.length).removePrefix("/")
    if (!query.startsWith("?")) return null
    // Android's HTTP parser rejects app schemes. Parse just the query on a fixed authority.
    return parseUrl("https://auth/$query")
}

/** Avoid surfacing an exception that could contain part of the decoded JSON or a credential. */
class AccountStorageUnavailable : IllegalStateException("Saved accounts are unavailable")

private inline fun <T> protectedStorage(block: () -> T): T = try {
    block()
} catch (_: Exception) {
    throw AccountStorageUnavailable()
}

/** A missing list is empty. An unreadable list must stop every operation that could replace it. */
class AccountStore internal constructor(
    private val read: () -> List<Account>,
    private val write: (List<Account>, Boolean) -> Unit,
) {
    constructor() : this(Companion::readAccounts, Companion::writeAccounts)

    fun load(): List<Account> = withAccountLock { protectedStorage(read) }

    fun loadOrNull(): List<Account>? = try { load() } catch (_: AccountStorageUnavailable) { null }

    fun save(list: List<Account>, commit: Boolean = true) = withAccountLock {
        protectedStorage {
            read()
            write(list, commit)
        }
    }

    /** Capture before the first load. A suspended reader needs only the latest state,
     * not credentials retained in a process-wide event or an obsolete response. */
    fun renewals(onUnavailable: () -> Unit = {}): Flow<List<Account>> {
        val initial = renewalRevision.value
        return renewalRevision.dropWhile { it == initial }.mapNotNull {
            loadOrNull().also { current -> if (current == null) onUnavailable() }
        }
    }

    /** A background rotation can finish before the UI collects its revision. Edit
     * the current list under the same lock instead of saving an earlier snapshot. */
    private fun edit(change: (List<Account>) -> List<Account>): List<Account> =
        withAccountLock {
            val current = protectedStorage(read)
            change(current).also { if (it != current) protectedStorage { write(it, true) } }
        }

    fun prefer(a: Account) = edit { current ->
        if (current.none { it.key == a.key }) current else current.map {
            if (it.network == a.network) it.copy(preferred = it.key == a.key) else it
        }
    }

    fun remove(key: String) = edit { current -> current.filterNot { it.key == key } }

    fun signIn(a: Account) = edit { current -> current.filterNot { it.key == a.key } + a }

    fun replace(previous: Account, updated: Account) = edit { current ->
        require(previous.key == updated.key)
        current.map {
            if (it.key == previous.key && it.copy(preferred = previous.preferred) == previous)
                updated.copy(preferred = it.preferred)
            else it
        }
    }

    /** Bind a foreground request to the list it started with. Late responses can
     * neither revive an account nor replace the credentials of a newer sign-in. */
    fun renewalFor(accounts: List<Account>): (Account) -> Unit = { updated ->
        accounts.firstOrNull { it.key == updated.key }?.let { renew(it, updated) }
    }

    /** A foreground save or another worker may have changed the list during the request. */
    internal fun renew(previous: Account, updated: Account): Account? = withAccountLock {
        if (updated.key != previous.key) return@withAccountLock null
        val accounts = protectedStorage(read)
        val saved = accounts.firstOrNull { it.key == previous.key } ?: return@withAccountLock null
        // A Bluesky handle can move to a different DID.
        if (previous.network == Network.Bluesky && previous.extra != null &&
            (previous.extra != saved.extra || previous.extra != updated.extra)) return@withAccountLock null
        // Overlapping inbox readers can receive the same renewal. Only the first needs to write.
        if (saved.token == updated.token && saved.refresh == updated.refresh) return@withAccountLock saved
        if (saved.token != previous.token || saved.refresh != previous.refresh) return@withAccountLock null
        val next = saved.copy(token = updated.token, refresh = updated.refresh)
        protectedStorage { write(accounts.map { if (it === saved) next else it }, true) }
        renewalRevision.value++
        next
    }

    var pending: PendingAuth?
        get() = withAccountLock {
            protectedStorage {
                prefs.getString("pendingV2", null)?.let {
                    json.decodeFromString<PendingAuth>(Vault.open(it, VaultPurpose.Pending))
                }
            }
        }
        set(v) = withAccountLock {
            protectedStorage {
                val sealed = v?.let { Vault.seal(json.encodeToString(it), VaultPurpose.Pending) }
                prefs.edit(commit = true) {
                    if (sealed == null) remove("pendingV2") else putString("pendingV2", sealed)
                    remove("pending")
                }
            }
        }

    /** Claim one matching callback before launching the exchange. Leave a newer login alone. */
    fun takeRedirect(url: Url): PendingAuth? = withAccountLock {
        val request = pending?.takeIf { it.matchesRedirect(url) } ?: return@withAccountLock null
        pending = null
        request
    }

    private companion object {
        val renewalRevision = MutableStateFlow(0L)
        val prefs by lazy { keyValues("accounts") }
        val json = Json { ignoreUnknownKeys = true }

        fun readAccounts(): List<Account> {
            // Invalidate any browser flow from a version that stored its secret as plaintext.
            if (prefs.contains("pending")) prefs.edit(commit = true) { remove("pending") }
            if (prefs.contains("sealedV2")) {
                val sealed = checkNotNull(prefs.getString("sealedV2", null))
                return json.decodeFromString(Vault.open(sealed, VaultPurpose.Accounts))
            }
            val old = when {
                prefs.contains("sealed") -> Vault.openLegacyAccounts(checkNotNull(prefs.getString("sealed", null)))
                prefs.contains("list") -> checkNotNull(prefs.getString("list", null))
                else -> return emptyList()
            }
            val accounts = json.decodeFromString<List<Account>>(old)
            writeAccounts(accounts, true)
            return accounts
        }

        fun writeAccounts(list: List<Account>, commit: Boolean) {
            val sealed = Vault.seal(json.encodeToString(list), VaultPurpose.Accounts)
            prefs.edit(commit = commit) {
                putString("sealedV2", sealed)
                remove("sealed")
                remove("list")
            }
        }
    }
}

fun newState() = kotlin.uuid.Uuid.random().toString()

/** A bare server name and optional port. Keep the displayed name and the request authority identical. */
internal fun serverAuthority(input: String): String {
    if (input.isEmpty() || input.length > 259 || input.any { it !in '!'..'~' }) return ""
    val host = input.lowercase()
    val name = host.substringBefore(':')
    if (name.length !in 1..253) return ""
    val labels = name.split('.')
    if (labels.any { part -> part.length !in 1..63 || part.first() == '-' || part.last() == '-' ||
            part.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' } }) return ""
    // Reject non-canonical numeric addresses, which URL parsers can interpret differently.
    if (labels.last().all { it in '0'..'9' } || labels.last().startsWith("0x")) {
        if (labels.size != 4 || labels.any { it.toIntOrNull() !in 0..255 || it.length > 1 && it.startsWith('0') }) return ""
    }
    if (':' in host) {
        val port = host.substringAfter(':')
        if (port.startsWith('0') || port.any { it !in '0'..'9' } || port.toIntOrNull() !in 1..65535) return ""
    }
    return host
}

/** Normalises what people type as a server: "https://Mastodon.Social/" -> "mastodon.social". */
fun cleanHost(input: String): String {
    val value = input.trim()
    val address = when {
        value.startsWith("https://", ignoreCase = true) -> value.drop(8)
        value.startsWith("http://", ignoreCase = true) -> value.drop(7)
        else -> value
    }
    return serverAuthority(address.substringBefore('/').substringBefore('?'))
}

private const val BECH32 = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

/** Accepts an npub (NIP-19) or a 64-char hex public key and returns hex, or null if it isn't valid. */
fun nostrPubkeyHex(input: String): String? = nostrKeyHex(input, "npub")

/** Same for private keys: an nsec or 64-char hex. */
fun nostrSecretHex(input: String): String? = nostrKeyHex(input, "nsec")

private fun nostrKeyHex(input: String, hrp: String): String? {
    val s = input.trim().lowercase()
    if (s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' }) return s
    if (!s.startsWith(hrp + "1")) return null
    val values = s.substring(hrp.length + 1).map { c -> BECH32.indexOf(c).also { if (it < 0) return null } }
    if (values.size < 6 || bech32Polymod(hrp, values) != 1) return null
    var acc = 0
    var bits = 0
    val out = mutableListOf<Byte>()
    for (v in values.dropLast(6)) {
        acc = (acc shl 5) or v
        bits += 5
        while (bits >= 8) {
            bits -= 8
            out += ((acc shr bits) and 0xff).toByte()
        }
    }
    return out.toByteArray().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }.takeIf { it.length == 64 }
}

/** NIP-19 encoding of a 32-byte hex key, e.g. bech32("nsec", secret) for the backup screen. */
fun bech32(hrp: String, hex: String): String {
    val bytes = hex.chunked(2).map { it.toInt(16) }
    val data = mutableListOf<Int>()
    var acc = 0
    var bits = 0
    for (b in bytes) {
        acc = (acc shl 8) or b
        bits += 8
        while (bits >= 5) {
            bits -= 5
            data += (acc shr bits) and 31
        }
    }
    if (bits > 0) data += (acc shl (5 - bits)) and 31
    val mod = bech32Polymod(hrp, data + List(6) { 0 }) xor 1
    val checksum = (0 until 6).map { (mod shr (5 * (5 - it))) and 31 }
    return hrp + "1" + (data + checksum).joinToString("") { BECH32[it].toString() }
}

private fun bech32Polymod(hrp: String, data: List<Int>): Int {
    val gen = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
    var chk = 1
    val expanded = hrp.map { it.code shr 5 } + 0 + hrp.map { it.code and 31 } + data
    for (v in expanded) {
        val top = chk ushr 25
        chk = ((chk and 0x1ffffff) shl 5) xor v
        for (i in 0 until 5) if ((top shr i) and 1 == 1) chk = chk xor gen[i]
    }
    return chk
}

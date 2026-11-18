package app.marumaru.model

import app.marumaru.features.Discover
import app.marumaru.features.Lists
import app.marumaru.features.Social
import app.marumaru.net.get
import app.marumaru.net.http
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.platform.Vault
import android.content.Context
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.util.UUID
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
)

const val REDIRECT_URI = "marumaru://auth"

/**
 * Tokens and keys live in app-private storage (backup disabled), encrypted with an AES key that never
 * leaves the Android Keystore. Lists saved by older builds in plain text are re-saved encrypted on first load.
 */
class AccountStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<Account> {
        prefs.getString("sealed", null)?.let { sealed ->
            return runCatching { json.decodeFromString<List<Account>>(Vault.open(sealed)) }.getOrNull().orEmpty()
        }
        val legacy = prefs.getString("list", null)?.let { runCatching { json.decodeFromString<List<Account>>(it) }.getOrNull() }.orEmpty()
        if (legacy.isNotEmpty()) save(legacy)
        return legacy
    }

    fun save(list: List<Account>) = prefs.edit {
        putString("sealed", Vault.seal(json.encodeToString(list)))
        remove("list")
    }

    var pending: PendingAuth?
        get() = prefs.getString("pending", null)?.let { runCatching { json.decodeFromString<PendingAuth>(it) }.getOrNull() }
        set(v) = prefs.edit { if (v == null) remove("pending") else putString("pending", json.encodeToString(v)) }
}

fun newState() = UUID.randomUUID().toString()

/** Normalises what people type as a server: "https://Mastodon.Social/" -> "mastodon.social". */
fun cleanHost(input: String) = input.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').lowercase()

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
    val out = ByteArrayOutputStream()
    for (v in values.dropLast(6)) {
        acc = (acc shl 5) or v
        bits += 5
        while (bits >= 8) {
            bits -= 8
            out.write((acc shr bits) and 0xff)
        }
    }
    return out.toByteArray().joinToString("") { "%02x".format(it) }.takeIf { it.length == 64 }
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

package app.marumaru

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Tokens and keys live in app-private storage (backup disabled), encrypted with an AES key that never
 * leaves the Android Keystore. Lists saved by older builds in plain text are re-saved encrypted on first load.
 */
class AccountStore(ctx: Context) : PendingStore {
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

    override var pending: PendingAuth?
        get() = prefs.getString("pending", null)?.let { runCatching { json.decodeFromString<PendingAuth>(it) }.getOrNull() }
        set(v) = prefs.edit { if (v == null) remove("pending") else putString("pending", json.encodeToString(v)) }
}


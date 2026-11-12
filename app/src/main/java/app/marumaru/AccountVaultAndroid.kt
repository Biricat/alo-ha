package app.marumaru

import android.content.Context
import androidx.core.content.edit

/**
 * Tokens and keys live in app-private storage (backup disabled), encrypted with an AES key that never leaves the
 * Android Keystore. Same preference file and keys as before; lists saved by older builds in plain text ("list") are
 * re-saved encrypted on first load.
 */
private class AndroidAccountVault(ctx: Context) : AccountVault {
    private val prefs = ctx.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    override fun readAccounts(): String? {
        prefs.getString("sealed", null)?.let { return runCatching { Vault.open(it) }.getOrNull() }
        return prefs.getString("list", null)?.also { writeAccounts(it) }
    }

    override fun writeAccounts(json: String) = prefs.edit {
        putString("sealed", Vault.seal(json))
        remove("list")
    }

    // AI keys stay where earlier builds kept them: sealed in the "settings" preferences.
    private val settings = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    override fun readSecret(name: String) = settings.getString(name, null)?.let { runCatching { Vault.open(it) }.getOrNull() }
    override fun writeSecret(name: String, value: String?) = settings.edit { if (value == null) remove(name) else putString(name, Vault.seal(value)) }

    override var pending: String?
        get() = prefs.getString("pending", null)
        set(v) = prefs.edit { if (v == null) remove("pending") else putString("pending", v) }
}

/** The process's account store (the app and its background workers share it). */
fun accountStore(ctx: Context): AccountStore = synchronized(AndroidAccountVault::class) {
    Session.store ?: AccountStore(AndroidAccountVault(ctx.applicationContext)).also { Session.store = it }
}

package app.marumaru.ui.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.marumaru.platform.AppContext
import app.marumaru.platform.KeyValues
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual fun draftStorage(prefs: KeyValues): DraftStorage {
    val home = AppContext.context.getSharedPreferences("home", Context.MODE_PRIVATE)
    val resolver = AppContext.context.contentResolver
    val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
    val key = "draftReadGrants"
    val grants = DraftGrants(
        owned = home.getStringSet(key, null).orEmpty(),
        take = { ref ->
            runCatching {
                val uri = Uri.parse(ref)
                if (resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) false
                else {
                    resolver.takePersistableUriPermission(uri, read)
                    true
                }
            }.getOrDefault(false)
        },
        release = { ref -> runCatching { resolver.releasePersistableUriPermission(Uri.parse(ref), read) } },
        remember = { home.edit().putStringSet(key, it).apply() },
    )
    return DraftStorage(
        grants = grants,
        protection = DraftProtection(),
        read = { prefs.getString("drafts", null) },
        write = { value, commit ->
            val edit = home.edit().putString("drafts", value)
            if (commit) check(edit.commit()) else edit.apply()
        },
        flush = {
            withContext(Dispatchers.IO) {
                // Force a checked disk write to the same preferences without replacing
                // a newer autosave while this checkpoint waits on the IO dispatcher.
                check(home.edit().putString("draftCheckpoint", UUID.randomUUID().toString()).commit())
            }
        },
    )
}

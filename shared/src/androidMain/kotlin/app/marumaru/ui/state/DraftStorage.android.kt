package app.marumaru.ui.state

import android.content.Context
import app.marumaru.platform.AppContext
import app.marumaru.platform.KeyValues
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual fun draftStorage(prefs: KeyValues): DraftStorage {
    val home = AppContext.context.getSharedPreferences("home", Context.MODE_PRIVATE)
    return DraftStorage(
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

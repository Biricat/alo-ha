package app.marumaru.ui.state

import app.marumaru.net.json
import app.marumaru.platform.KeyValues
import kotlinx.serialization.encodeToString

internal expect fun draftStorage(prefs: KeyValues): DraftStorage

/** Never overwrite a draft list that could not be read or decoded. */
internal class DraftStorage(
    private val read: () -> String?,
    private val write: (String, Boolean) -> Unit,
    val flush: suspend () -> Unit = {},
) {
    private var ready = false

    fun restore(): List<SavedDraft> {
        val drafts = read()?.let { json.decodeFromString<List<SavedDraft>>(it) }.orEmpty()
        ready = true
        return drafts
    }

    fun save(drafts: List<SavedDraft>, commit: Boolean = false) {
        check(ready)
        write(json.encodeToString(drafts), commit)
    }
}

/** Read the old preference only until the first successful atomic replacement. */
internal fun fileDraftStorage(
    readFile: () -> String?,
    replace: (String) -> Unit,
    legacy: () -> String?,
    removeLegacy: () -> Unit,
) = DraftStorage(
    read = { readFile() ?: legacy() },
    write = { value, _ ->
        replace(value)
        if (legacy() != null) removeLegacy()
    },
)

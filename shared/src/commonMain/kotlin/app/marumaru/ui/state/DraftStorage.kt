package app.marumaru.ui.state

import app.marumaru.net.json
import app.marumaru.platform.KeyValues
import kotlinx.serialization.encodeToString

internal expect fun draftStorage(prefs: KeyValues): DraftStorage

/** Never overwrite a draft list that could not be read or decoded. */
internal class DraftStorage(
    private val read: () -> String?,
    private val write: (String, Boolean) -> Unit,
    private val media: DraftMedia? = null,
    private val grants: DraftGrants? = null,
    flush: suspend () -> Unit = {},
) {
    private var ready = false
    private var revision = 0L
    private var written = 0L

    val flush: suspend () -> Unit = {
        val pending = revision
        flush()
        if (ready && pending == revision && written == revision) grants?.confirmed()
    }

    fun restore(): List<SavedDraft> {
        ready = false
        val drafts = read()?.let { json.decodeFromString<List<SavedDraft>>(it) }.orEmpty()
        val restored = media?.restore(drafts) ?: drafts
        grants?.restore(restored)
        ready = true
        return restored
    }

    fun save(drafts: List<SavedDraft>, commit: Boolean = false) {
        check(ready)
        val value = json.encodeToString(media?.forDisk(drafts) ?: drafts)
        revision++
        media?.preparing(drafts)
        grants?.prepare(drafts)
        write(value, commit)
        written = revision
        if (commit) grants?.confirmed()
        media?.committed(drafts)
    }

    fun picked(ref: String) { if (ready) grants?.picked(ref) }

    fun preserveUndo(draft: SavedDraft?) {
        if (!ready) return
        media?.preserveUndo(draft)
        grants?.preserveUndo(draft)
    }
}

/** Read the old preference only until the first successful atomic replacement. */
internal fun fileDraftStorage(
    readFile: () -> String?,
    replace: (String) -> Unit,
    legacy: () -> String?,
    removeLegacy: () -> Unit,
    media: DraftMedia? = null,
) = DraftStorage(
    media = media,
    read = { readFile() ?: legacy() },
    write = { value, _ ->
        replace(value)
        if (legacy() != null) removeLegacy()
    },
)

package app.marumaru.ui.state

import app.marumaru.net.json
import app.marumaru.platform.KeyValues
import app.marumaru.platform.Vault
import app.marumaru.platform.VaultPurpose
import kotlinx.serialization.encodeToString

internal expect fun draftStorage(prefs: KeyValues): DraftStorage

/** Both production stores use the same authenticated format. Plain JSON is read once on upgrade. */
internal class DraftProtection(
    private val seal: (String) -> String = { Vault.seal(it, VaultPurpose.Drafts) },
    private val open: (String) -> String = { Vault.open(it, VaultPurpose.Drafts) },
) {
    private val prefix = "drafts-v2:"
    fun encrypted(value: String) = value.startsWith(prefix)
    fun encode(value: String) = prefix + seal(value)
    fun decode(value: String) = if (encrypted(value)) open(value.removePrefix(prefix)) else value
}

/** Never overwrite a draft list that could not be read or decoded. */
internal class DraftStorage(
    private val read: () -> String?,
    private val write: (String, Boolean) -> Unit,
    private val media: DraftMedia? = null,
    private val grants: DraftGrants? = null,
    private val protection: DraftProtection? = null,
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
        val raw = read()
        val drafts = raw?.let { json.decodeFromString<List<SavedDraft>>(protection?.decode(it) ?: it) }.orEmpty()
        if (raw != null && protection != null && !protection.encrypted(raw)) {
            // Never remove an old copy until a readable replacement has been written.
            write(protection.encode(raw), true)
        }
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
        write(protection?.encode(value) ?: value, commit)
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
    protection: DraftProtection? = null,
) = DraftStorage(
    protection = protection,
    media = media,
    read = { readFile() ?: legacy() },
    write = { value, _ ->
        replace(value)
        if (legacy() != null) removeLegacy()
    },
)

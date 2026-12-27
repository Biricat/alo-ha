package app.marumaru.ui.state

/** Own only picker copies in our directory. Paths outside it may belong to other features. */
internal class DraftMedia(
    private val directory: String,
    private val initialFiles: () -> List<String>,
    private val remove: (String) -> Unit,
) {
    private val prefix = "$directory/"
    private var saved = emptySet<String>()
    private var undo = emptySet<String>()
    private var pending = emptySet<String>()
    private var swept = false

    private fun managed(ref: String) = ref.startsWith(prefix) && name.matches(ref.removePrefix(prefix))

    private fun List<SavedDraft>.references() = buildSet {
        for (draft in this@references) {
            draft.photos.forEach { if (managed(it.ref)) add(it.ref) }
            draft.video?.takeIf(::managed)?.let { add(it) }
        }
    }

    private fun List<SavedDraft>.mapRefs(convert: (String) -> String) = map { draft ->
        draft.copy(
            photos = draft.photos.map { it.copy(ref = convert(it.ref)) },
            video = draft.video?.let(convert),
        )
    }

    // iOS can move the app container. Rebuild absolute paths from the current location.
    fun forDisk(drafts: List<SavedDraft>) = drafts.mapRefs {
        if (managed(it)) "$FOLDER/" + it.removePrefix(prefix) else it
    }

    fun restore(drafts: List<SavedDraft>): List<SavedDraft> {
        val resolved = drafts.mapRefs {
            val file = it.removePrefix("$FOLDER/")
            if (file != it && name.matches(file)) prefix + file else it
        }
        saved = resolved.references()
        // A cancelled pick or process death may leave copies without a draft. Never sweep
        // during editing or when the draft index could not be decoded.
        if (!swept) {
            swept = true
            val files = runCatching { initialFiles() }.getOrDefault(emptyList())
            release(files.filter(name::matches).map { prefix + it })
        }
        return resolved
    }

    // A failed Undo can leave an attachment only in memory. A subsequent deletion
    // must not release that copy when it replaces the previous Undo action.
    fun preparing(drafts: List<SavedDraft>) {
        pending = pending + drafts.references()
    }

    fun committed(drafts: List<SavedDraft>) {
        val previous = saved + pending
        saved = drafts.references()
        pending = emptySet()
        release(previous)
    }

    fun preserveUndo(draft: SavedDraft?) {
        val previous = undo
        undo = listOfNotNull(draft).references()
        release(previous)
    }

    private fun release(paths: Collection<String>) {
        for (ref in paths) if (ref !in saved && ref !in undo && ref !in pending) runCatching { remove(ref) }
    }

    companion object {
        const val FOLDER = "draft-media"
        private val name = Regex("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}([.][a-zA-Z0-9]{1,12})?")
    }
}

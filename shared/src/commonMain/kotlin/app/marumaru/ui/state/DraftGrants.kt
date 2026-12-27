package app.marumaru.ui.state

/** Track only read grants acquired for drafts. Never delete the user's original media. */
internal class DraftGrants(
    owned: Set<String>,
    private val take: (String) -> Boolean,
    private val release: (String) -> Unit,
    private val remember: (Set<String>) -> Unit,
) {
    private val grants = owned.toMutableSet()
    private var current = emptySet<String>()
    private var undo = emptySet<String>()
    private var durable = false

    private fun List<SavedDraft>.references() = buildSet {
        for (draft in this@references) {
            draft.photos.forEach { if (it.ref.startsWith("content://")) add(it.ref) }
            draft.video?.takeIf { it.startsWith("content://") }?.let { add(it) }
        }
    }

    fun restore(drafts: List<SavedDraft>) {
        current = drafts.references()
        confirmed()
    }

    // The OS may have revoked a previously persisted grant. A re-pick restores
    // temporary access even when the URI and the saved draft are unchanged.
    fun picked(ref: String) {
        if ((ref in current || ref in grants) && take(ref) && grants.add(ref)) remember(grants.toSet())
    }

    fun prepare(drafts: List<SavedDraft>) {
        durable = false
        val next = drafts.references()
        val before = grants.size
        // A provider may grant only temporary access. Recheck readability when reopening.
        for (ref in next) if (ref !in current && ref !in grants && take(ref)) grants.add(ref)
        if (grants.size != before) remember(grants.toSet())
        current = next
    }

    fun preserveUndo(draft: SavedDraft?) {
        undo = listOfNotNull(draft).references()
        if (durable) confirmed()
    }

    // SharedPreferences.apply returns before disk replacement. Release after a checked
    // commit, a flush of this exact revision, or successful decoding on next launch.
    fun confirmed() {
        durable = true
        val stale = grants - current - undo
        if (stale.isEmpty()) return
        stale.forEach(release)
        grants.removeAll(stale)
        remember(grants.toSet())
    }
}

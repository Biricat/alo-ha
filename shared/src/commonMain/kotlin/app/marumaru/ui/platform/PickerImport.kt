package app.marumaru.ui.platform

/**
 * A selection owns its fresh copies until handoff to the draft. Providers finish in
 * arbitrary order, even after cancellation. Serialize callbacks on the UI thread.
 */
internal class PickerImport(
    count: Int,
    private val removeCopy: (String) -> Unit,
    private val deliver: (List<PickedFile>) -> Unit,
) {
    private val paths = arrayOfNulls<String>(count)
    private val cancellations = mutableListOf<() -> Unit>()
    private var remaining = count

    fun onCancel(cancel: () -> Unit) {
        cancellations += cancel
    }

    fun cancel() {
        if (remaining == 0) return
        remaining = 0
        cancellations.forEach { it() }
        cancellations.clear()
        paths.filterNotNull().forEach(removeCopy)
    }

    fun received(index: Int, path: String?) {
        if (remaining == 0) {
            path?.let(removeCopy)
            return
        }
        paths[index] = path
        if (--remaining != 0) return
        cancellations.clear()
        // A lower server limit may reject some copies during handoff. After that,
        // only draft storage can remove files, respecting Undo and shared references.
        var delivering = true
        val remove = removeCopy
        try {
            deliver(paths.filterNotNull().map { copy ->
                PickedFile(copy) { if (delivering) remove(copy) }
            })
        } finally {
            delivering = false
        }
    }
}

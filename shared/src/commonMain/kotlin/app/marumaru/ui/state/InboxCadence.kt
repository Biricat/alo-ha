package app.marumaru.ui.state

/** Only while Inbox is in the foreground. Back off when the newest event stays the same. */
internal class InboxCadence {
    private var first = true
    private var previous: String? = null
    private var delayMs = 30_000L

    fun next(newest: String?): Long {
        delayMs = if (first || newest != previous) 30_000L else (delayMs * 2).coerceAtMost(120_000L)
        previous = newest
        first = false
        return delayMs
    }
}

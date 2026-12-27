package app.marumaru.ui.state

import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Only while Inbox is in the foreground. Back off when the newest event stays the same. */
internal class InboxCadence(private val clock: TimeSource = TimeSource.Monotonic) {
    private var last: TimeMark? = null
    private var previous: String? = null
    private var delayMs = 30_000L

    /** A short interruption does not restart the interval or force a fresh read. */
    fun remaining(): Long = last?.let { (delayMs - it.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L) } ?: 0L

    fun next(newest: String?): Long {
        delayMs = if (last == null || newest != previous) 30_000L else (delayMs * 2).coerceAtMost(120_000L)
        previous = newest
        last = clock.markNow()
        return delayMs
    }
}

package app.marumaru

import app.marumaru.ui.state.InboxCadence
import org.junit.Assert.assertEquals
import org.junit.Test

class InboxCadenceTest {
    @Test fun fiveMinuteVisitWithTheSameFourMentionsAndReplies() {
        // One account. Both runs open Inbox at 0 and explicitly pull at 300 seconds.
        val events = listOf(7, 34, 83, 159)
        val checks = mutableListOf(0)
        val cadence = InboxCadence()
        while (true) {
            val newest = events.lastOrNull { it <= checks.last() }
            val next = checks.last() + (cadence.next(newest?.toString()) / 1000).toInt()
            if (next >= 300) break
            checks += next
        }
        checks += 300
        fun delays(at: List<Int>) = events.map { event -> at.first { it >= event } - event }
        assertEquals(listOf(293, 266, 217, 141), delays(listOf(0, 300)))
        assertEquals(listOf(0, 30, 60, 90, 120, 180, 210, 270, 300), checks)
        assertEquals(listOf(23, 26, 7, 21), delays(checks))
    }

    @Test fun aQuietInboxBacksOffAndNewActivityRestartsTheShortInterval() {
        val cadence = InboxCadence()
        assertEquals(listOf(30L, 60L, 120L, 120L, 30L), listOf(null, null, null, null, "new").map { cadence.next(it) / 1000 })
    }
}

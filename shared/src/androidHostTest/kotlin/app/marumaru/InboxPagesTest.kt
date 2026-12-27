package app.marumaru

import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.ui.state.InboxPages
import kotlin.time.Instant
import org.junit.Assert.*
import org.junit.Test

class InboxPagesTest {
    private fun event(key: String, at: Long, kind: NoticeKind = NoticeKind.Reaction, text: String = "") =
        Notice("$key:$at", Network.Mastodon, kind, null, text, Instant.fromEpochSeconds(at))

    @Test fun twoAccountsAdvanceThroughFilteredPagesUntilAMentionOrTheEnd() {
        val filter = FilterSpec(muted = listOf("spoiler"))
        val first = event("a", 4)
        val second = event("b", 8)
        var pages = InboxPages().first("a", listOf(first)).first("b", listOf(second))
        val muted = event("a", 3, NoticeKind.Mention, "spoiler")
        pages = pages.advanced("a", listOf(first, muted), setOf(first.id))
            .advanced("b", emptyList(), setOf(second.id)).finish(!filter.hidesNotice(muted), false)
        assertEquals(mapOf("a" to muted), pages.requests(false))
        assertTrue(pages.automatic)
        val mention = event("a", 2, NoticeKind.Mention)
        pages = pages.advanced("a", listOf(mention), setOf(muted.id)).finish(!filter.hidesNotice(mention), false)
        assertEquals(0, pages.skipped)
        assertEquals(mention, pages.next["a"])
        pages = pages.advanced("a", listOf(mention), setOf(mention.id))
        assertFalse(pages.hasOlder)
        // Periodic refresh must not start paging an exhausted account again.
        assertFalse(pages.first("a", listOf(event("a", 7))).hasOlder)
    }

    @Test fun twoEmptyRoundsLeaveManualProgressAvailable() {
        val pages = InboxPages().first("a", listOf(event("a", 9)))
            .finish(false, false).finish(false, false)
        assertFalse(pages.automatic)
        assertTrue(pages.hasOlder)
        assertFalse(pages.finish(false, true).automatic)
        assertTrue(pages.finish(true, false).automatic)
    }

    @Test fun retryKeepsTheFailedCursorAndLeavesTheSuccessfulAccountAlone() {
        val failed = event("b", 5)
        val pages = InboxPages().first("a", listOf(event("a", 4))).first("b", listOf(failed))
            .copy(failures = mapOf("b" to "Offline"))
        assertFalse(pages.automatic)
        assertEquals(mapOf("b" to failed), pages.requests(true))
        val recovered = pages.advanced("b", listOf(event("b", 1)), setOf(failed.id))
        assertTrue(recovered.requests(true).isEmpty())
        assertEquals(setOf("a", "b"), recovered.requests(false).keys)
        assertEquals(setOf("a"), pages.remove("b").requests(false).keys)
    }

    @Test fun repeatedTimeCursorEndsTheAccountEvenWhenTheIdChanges() {
        val notice = event("a", 4).copy(network = Network.Bluesky)
        assertFalse(InboxPages().first("a", listOf(notice))
            .advanced("a", listOf(notice.copy(id = "a:other")), setOf(notice.id)).hasOlder)
    }
}

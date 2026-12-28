package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.PageLookahead
import app.marumaru.ui.screens.PageViewport
import app.marumaru.ui.screens.popularViewport
import app.marumaru.ui.screens.previewWindow
import app.marumaru.ui.state.afterPage
import org.junit.Assert.*
import org.junit.Test

class PageLookaheadTest {
    @Test fun popularUsesOnlyMeasuredPostsForPagingAndPreviews() {
        val posts = List(6) { Post("$it", Network.Lemmy, "Lee", "@lee", null, Epoch, "Post") }
        // Six section rows, six posts, one footer.
        assertNull(popularViewport(posts, 0, 0, 0, "", false))
        assertNull(popularViewport(posts, 13, 1, 5, "h:Popular posts", false))
        assertNull(popularViewport(posts, 13, 4, 7, "p:2", false))
        assertNull(popularViewport(posts, 12, 8, 11, "popular-footer:5", false))
        val view = requireNotNull(popularViewport(posts, 13, 4, 7, "p:1", false))
        assertEquals(PageViewport(0, 1, 6, 1, false), view)
        assertEquals(2, previewWindow(view.first, view.last, false, view.backward, 300)?.next)
        assertEquals(PageViewport(3, 5, 6, 1, true), popularViewport(posts, 13, 9, 12, "popular-footer:6", true))
    }

    @Test fun filteredPopularFooterStopsAtTwoIdleReadsAndOffersManualPagingUnderDataSaver() {
        val footer = requireNotNull(popularViewport(emptyList(), 4, 0, 3, "popular-footer:0", false))
        val paging = PageLookahead()
        assertFalse(paging.shouldRequest(footer, 0, null, saving = true))
        assertTrue(paging.manual)
        assertTrue(paging.shouldRequest(footer, 100, null, saving = false))
        assertTrue(paging.shouldRequest(footer, 200, null, saving = false))
        assertFalse(paging.shouldRequest(footer, 300, null, saving = false))
        assertTrue(paging.manual)
    }

    /** Four visible rows, 100 ms per row. Simulate the same server response at each density. */
    @Test fun slowPageHasMoreTimeToArriveThanWithTheOldSixOrTwelveItemCutoff() {
        for (columns in listOf(1, 3)) {
            val lookahead = PageLookahead()
            val latency = 700L
            val steps = (0..56).map { row -> PageViewport(row * columns, (row + 4) * columns - 1, 60 * columns, columns, false) }
            val adaptive = steps.indices.first { lookahead.shouldRequest(steps[it], it * 100L, latency, false) }
            val fixed = steps.indexOfFirst { it.last >= it.total + 1 - (if (columns == 1) 6 else 12) }
            fun waitMs(step: Int) = (latency - (56 - step) * 100L).coerceAtLeast(0)
            assertTrue(waitMs(adaptive) < waitMs(fixed))
            assertEquals(0L, waitMs(adaptive))
            assertTrue(56 - adaptive <= 8)
        }
    }

    @Test fun twoTallPhotosCanCoverASlowPageOnlyAfterSustainedForwardMotion() {
        val paging = PageLookahead()
        fun at(row: Int, now: Long, delay: Long = 700, back: Boolean = false) =
            paging.shouldRequest(PageViewport(row, row + 1, 60, 1, back), now, delay, false)
        assertFalse(at(0, 0))
        assertFalse(at(50, 500)) // one big jump, eight rows left
        assertTrue(at(51, 620)) // seven rows at 120ms give the response 840ms
        assertFalse(at(50, 740, back = true))
        assertFalse(at(51, 860))
        assertFalse(at(52, 980, delay = 100))
        assertFalse(at(53, 2_200))
    }

    @Test fun directionSpeedAndHostTimingChangeTheTrigger() {
        fun request(elapsed: Long, latency: Long, backward: Boolean = false): Boolean {
            val lookahead = PageLookahead()
            lookahead.shouldRequest(PageViewport(0, 3, 11, 1, false), 0, latency, false)
            return lookahead.shouldRequest(PageViewport(1, 4, 11, 1, backward), elapsed, latency, false)
        }
        assertTrue(request(100, 700))
        assertFalse(request(600, 700))
        assertFalse(request(100, 100))
        assertFalse(request(100, 700, backward = true))
        assertFalse(PageLookahead().shouldRequest(PageViewport(0, 3, 5, 1, false), 0, 5_000, false))
    }

    @Test fun fillShortFirstPageThenStopUntilThereIsProgressOrAnExplicitTap() {
        val lookahead = PageLookahead()
        val empty = PageViewport(0, -1, 0, 1, false)
        val short = PageViewport(0, 1, 2, 1, false)
        assertTrue(lookahead.shouldRequest(empty, 0, null, false))
        assertTrue(lookahead.shouldRequest(short, 500, null, false))
        assertFalse(lookahead.shouldRequest(short, 1_000, null, false))
        assertTrue(lookahead.manual)
        assertTrue(lookahead.shouldRequest(PageViewport(1, 4, 5, 1, false), 2_000, null, false))
        assertFalse(lookahead.manual)
        assertFalse(lookahead.shouldRequest(short, 2_100, null, true))
        assertTrue(lookahead.manual)
        // Account or feed changes produce a new observer and budget.
        assertTrue(PageLookahead().shouldRequest(short, 3_000, null, false))
    }

    @Test fun duplicatePageWithAlternatingCursorsStopsOnlyTheAffectedSource() {
        val cursors = mapOf("primary" to "B", "other" to "C")
        assertEquals(mapOf("other" to "C"), cursors.afterPage("primary", "B", "A", setOf("A")))
        assertEquals(cursors, cursors.afterPage("primary", "stale", "D"))
    }
}

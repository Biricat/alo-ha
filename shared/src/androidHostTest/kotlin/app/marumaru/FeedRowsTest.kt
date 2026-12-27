package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Layout
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.VisiblePosts
import app.marumaru.ui.screens.feedRows
import app.marumaru.ui.state.interactionKey
import app.marumaru.ui.screens.translationWindow
import app.marumaru.ui.screens.visiblePost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRowsTest {
    private val text = Post("a", Network.Mastodon, "Lee", "@lee", null, Epoch, "Test")
    private val photo = text.copy(id = "b", media = listOf(Media("photo", null, null)))
    private val video = text.copy(id = "c", media = listOf(Media("video", "poster", 0.6f, video = true)))

    @Test fun accountsSharingAPostKeepIndependentInteractions() {
        val a = text.copy(via = "one")
        val b = text.copy(via = "two")
        val liked = a.copy(liked = true, likeRef = "first")
        val saved = b.copy(bookmarked = true)
        val edits = listOf(liked, saved).associateBy { it.interactionKey }
        fun shown(p: Post) = feedRows(listOf(p), Layout.Timeline, emptySet(), edits).single()
        assertEquals(liked, shown(a))
        assertEquals(saved, shown(b))
        assertEquals(text, shown(text))
    }

    @Test fun appendedMediaKeepsOrderAndUniqueKeys() {
        val page = listOf(text, photo, text, video, photo)
        val liked = photo.copy(liked = true)
        fun rows(layout: Layout) = feedRows(page, layout, emptySet(), mapOf(liked.interactionKey to liked))
        assertEquals(listOf(text, liked, video), rows(Layout.Timeline))
        assertEquals(listOf(liked, video), rows(Layout.Grid))
        assertEquals(listOf(video), rows(Layout.Shorts))
        assertEquals(listOf(video), rows(Layout.Video))
        assertEquals(listOf(text, video), feedRows(page, Layout.Compact, setOf("b"), emptyMap()))
    }

    @Test fun translationWorkStaysBoundedAtAnyScrollPosition() {
        assertEquals(0..11, translationWindow(-1, 100_000))
        assertEquals(50_000..50_011, translationWindow(50_001, 100_000))
        assertEquals(9..9, translationWindow(10, 10))
        assertTrue(translationWindow(30, 10).isEmpty())
        assertTrue(translationWindow(0, 0).isEmpty())
    }

    @Test fun paginationAndReactionsKeepDwellTime() {
        val tracker = VisiblePosts()
        val seen = mutableListOf<String>()
        val dwell = mutableListOf<Pair<Post, Long>>()
        fun frame(now: Long, vararg rows: Post) =
            tracker.update(rows.toList(), now, { seen += it.id }, { post, time -> dwell += post to time })
        frame(100, text, photo)
        val liked = photo.copy(liked = true)
        frame(1_000, text, liked, video)
        frame(2_000, liked, video)
        frame(5_000, video)
        assertEquals(listOf("a", "b", "c"), seen)
        assertEquals(listOf(text to 1_900L, liked to 4_900L), dwell)
    }

    @Test fun listAndGridUseDisplayedKeysAndSkipHeadersFootersAndOldPositions() {
        val page = listOf(text, photo, video)
        val grid = feedRows(page, Layout.Grid, emptySet(), emptyMap())
        val tiles = listOf("header", "b", "c", "footer")
        assertEquals(listOf(photo, video), tiles.mapIndexedNotNull { i, key -> grid.visiblePost(i, key, headerRows = 1) })
        assertEquals(text, page.visiblePost(0, "a"))
        // The list now starts with another post, but layout still reports the previous key.
        assertEquals(null, page.visiblePost(0, "b"))
        assertEquals(null, grid.visiblePost(1, "b"))
    }

    @Test fun coveredAndBackgroundIntervalsDoNotCountAsReadingOrNewImpressions() {
        val tracker = VisiblePosts()
        val seen = mutableListOf<String>()
        val dwell = mutableListOf<Pair<Post, Long>>()
        fun frame(now: Long, vararg rows: Post) =
            tracker.update(rows.toList(), now, { seen += it.id }, { post, time -> dwell += post to time })
        frame(100, text, photo)
        tracker.pause(600) // a thread covers Home
        tracker.pause(1_600) // the app also goes to the background
        assertTrue(dwell.isEmpty())
        val liked = photo.copy(liked = true)
        frame(60_000, liked, video)
        assertEquals(listOf(text to 500L), dwell)
        tracker.pause(61_000) // switch to another Home page
        frame(100_000, liked, video)
        frame(101_000)
        assertEquals(listOf("a", "b", "c"), seen)
        assertEquals(listOf(text to 500L, liked to 2_500L, video to 2_000L), dwell)
    }
}

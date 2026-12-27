package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Layout
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.VisiblePosts
import app.marumaru.ui.screens.feedRows
import app.marumaru.ui.screens.translationWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRowsTest {
    private val text = Post("a", Network.Mastodon, "Lee", "@lee", null, Epoch, "Test")
    private val photo = text.copy(id = "b", media = listOf(Media("photo", null, null)))
    private val video = text.copy(id = "c", media = listOf(Media("video", "poster", 0.6f, video = true)))

    @Test fun appendedMediaKeepsOrderAndUniqueKeys() {
        val page = listOf(text, photo, text, video, photo)
        val liked = photo.copy(liked = true)
        fun rows(layout: Layout) = feedRows(page, layout, emptySet(), mapOf("b" to liked))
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
}

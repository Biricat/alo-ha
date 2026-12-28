package app.marumaru

import app.marumaru.features.Profile
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.net.Page
import app.marumaru.ui.state.DiscoverCursor
import app.marumaru.ui.state.afterPage
import app.marumaru.ui.state.appendPage
import app.marumaru.ui.state.pagesToRead
import org.junit.Assert.*
import org.junit.Test

class PageCursorsTest {
    @Test fun discoverStopsCursorCyclesPerNetworkAndAllowsTheInitialLoopsCursor() {
        val posts = listOf(Post("p", Network.Loops, "Lee", "@lee", null, Epoch, "Post"))
        val first = DiscoverCursor("").after(Page(posts, "A"))
        assertEquals("A", first.next)
        val second = first.after(Page(posts, "B"))
        assertNull(second.after(Page(posts, "A")).next)
        assertNull(second.after(Page(posts, "B")).next)
        assertNull(second.after(Page(emptyList(), "C")).next)
        assertEquals("A", DiscoverCursor("B").after(Page(posts, "A")).next)
    }

    @Test fun retryOnlyTheFailedPageWithItsExactCursor() {
        val first = mapOf("a" to "a2", "b" to "b2")
        val mixed = first.afterPage("b", "b2", "b3")
        val failures = mapOf("a" to "Offline")
        assertTrue(mixed.pagesToRead(failures, retry = false).isEmpty())
        assertEquals(mapOf("a" to "a2"), mixed.pagesToRead(failures, retry = true))
        val recovered = mixed.afterPage("a", "a2", "a3")
        assertTrue(recovered.pagesToRead(emptyMap(), retry = true).isEmpty())
        assertEquals(mapOf("a" to "a3", "b" to "b3"), recovered.pagesToRead(emptyMap(), retry = false))
    }

    @Test fun searchCursorsEndOnNullOrRepeatAndIgnoreLateResponses() {
        val cursors = mapOf(Network.Mastodon to "2", Network.Lemmy to "3")
        assertSame(cursors, cursors.afterPage(Network.Lemmy, "2", "4"))
        val last = cursors.afterPage(Network.Mastodon, "2", null)
        assertEquals(mapOf(Network.Lemmy to "3"), last)
        assertTrue(last.afterPage(Network.Lemmy, "3", "3").isEmpty())
        assertTrue(last.afterPage(Network.Lemmy, "3", "").isEmpty())
    }

    @Test fun profileRetryPreservesLoadedLabelsAndRemovesDuplicatesWithinAndAcrossPages() {
        val person = Person(Network.Mastodon, "42", "Lee", "@lee", null, "test.example")
        val top = Post("top", Network.Mastodon, "Lee", "@lee", null, Epoch, "Top", imageLabels = listOf("cat"))
        val next = top.copy(id = "next")
        val profile = Profile(person, listOf(top), next = "2")
        val page = Page(listOf(top.copy(imageLabels = emptyList()), next, next), "3")
        val recovered = profile.appendPage("2", page)
        assertEquals(listOf(top, next), recovered.posts)
        assertSame(recovered, recovered.appendPage("2", page))
        assertNull(recovered.appendPage("3", page).next)
    }
}

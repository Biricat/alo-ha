package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.state.FeedRefresh
import app.marumaru.ui.state.FeedState
import org.junit.Assert.*
import org.junit.Test

class FeedRefreshTest {
    private fun post(id: String) = Post(id, Network.Mastodon, "Lee", "@lee", null, Epoch, "Text")
    private val first = post("a")
    private val other = post("b")
    private val start = FeedState(loading = true, version = 12)

    @Test fun anotherHostCanFinishDuringTheFirstPictureCheck() {
        for (reverse in listOf(false, true)) {
            val run = FeedRefresh(12)
            val pending = first.copy(picturesPending = true)
            var state = run.arrive(start, listOf(pending), emptySet(), 1)
            assertTrue(state.loading)
            state = run.sourceDone(state, "a.example", "a2")
            fun check() {
                state = run.checked(state.copy(posts = state.posts.map { if (it.id == first.id) first else it }), setOf("a"), 80)
            }
            if (reverse) check()
            state = run.arrive(state, listOf(other), setOf("b"), 100)
            state = run.sourceDone(state, "b.example", "b2")
            if (!reverse) check()
            assertFalse(state.loading)
            assertEquals(if (reverse) listOf(first, other) else listOf(other, first), state.posts)
            assertEquals(mapOf("a.example" to "a2", "b.example" to "b2"), state.next)
            val changed = state.copy(posts = state.posts.map { it.copy(liked = true) }, next = state.next + ("b.example" to "b3"))
            state = run.finish(run.arrive(changed, listOf(other), setOf("b"), 150), 200)
            assertEquals(changed.posts, state.posts)
            assertEquals("b3", state.next["b.example"])
        }
    }

    @Test fun emptyAndFilteredResponsesCannotWin() {
        val run = FeedRefresh(12)
        val empty = run.sourceDone(start, "no matches", "older")
        val filtered = run.arrive(empty, listOf(first), emptySet(), 10)
        assertTrue(filtered.loading)
        assertTrue(run.checked(filtered, setOf("old"), 30).loading)
        val fresh = run.arrive(filtered, listOf(other), setOf("b"), 80)
        assertFalse(fresh.loading)
        assertEquals(80L, fresh.updatedAt)
        assertEquals(listOf(other, first), fresh.posts)
        assertEquals("older", fresh.next["no matches"])
    }

    @Test fun staleGenerationCannotWriteRowsOrCursors() {
        val run = FeedRefresh(11)
        assertSame(start, run.arrive(start, listOf(first), setOf("a"), 10))
        assertSame(start, run.sourceDone(start, "a", "cursor"))
        assertSame(start, run.checked(start, setOf("a"), 50))
        assertSame(start, run.finish(start, 100))
    }

    @Test fun offlineKeepsPreviousSnapshotButAuthoritativeEmptyClearsIt() {
        val run = FeedRefresh(12)
        val cached = start.copy(posts = listOf(other), updatedAt = 4)
        val offline = run.finish(cached.copy(errors = listOf("offline")), 50)
        assertEquals(cached.posts, offline.posts)
        assertEquals(4L, offline.updatedAt)
        val empty = run.finish(run.sourceDone(cached, "host", null), 50)
        assertTrue(empty.posts.isEmpty())
        assertFalse(empty.loading)
        assertEquals(50L, empty.updatedAt)
    }

    @Test fun repeatedRowsDoNotBeatAnotherHostsFirstNewResult() {
        val run = FeedRefresh(12)
        val cached = start.copy(posts = listOf(first.copy(liked = true)))
        val repeat = run.arrive(cached, listOf(first), setOf("a"), 10)
        assertTrue(repeat.loading)
        assertEquals(cached.posts, repeat.posts)
        assertTrue(run.checked(repeat, setOf("a"), 40).loading)
        val fresh = run.arrive(repeat, listOf(other), setOf("b"), 80)
        assertEquals(listOf(other) + cached.posts, fresh.posts)
        assertFalse(fresh.loading)
    }

    @Test fun emptyRecommendationsKeepTheCurrentListReadable() {
        val run = FeedRefresh(12, keepIfEmpty = true)
        val cached = start.copy(posts = listOf(first))
        val done = run.finish(run.sourceDone(cached, "server", null), 100)
        assertEquals(cached.posts, done.posts)
        assertFalse(done.loading)
    }
}

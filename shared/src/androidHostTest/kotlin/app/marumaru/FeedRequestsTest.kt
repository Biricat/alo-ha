package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.state.AllTab
import app.marumaru.ui.state.FeedRefresh
import app.marumaru.ui.state.FeedRequests
import app.marumaru.ui.state.FeedState
import app.marumaru.ui.state.FollowingTab
import app.marumaru.ui.state.ForYouTab
import app.marumaru.ui.state.deviceFollowTabs
import app.marumaru.ui.state.feedFileName
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class FeedRequestsTest {
    @Test fun customSearchEndsOnCoverAndOnlyRepeatsIfInterruptedOrRefreshed() {
        val requests = FeedRequests()
        val key = "custom:coast"
        val first = Job()
        val leave = requests.widen(key) { first }
        leave()
        assertTrue(first.isCancelled)
        val retry = Job()
        val hide = requests.widen(key) { retry }
        leave()
        assertTrue(retry.isActive)
        retry.complete()
        hide()
        requests.widen(key) { error("Already checked this feed version") }
        requests.refresh(key) { Job() }
        val fresh = Job()
        requests.widen(key) { fresh }
        requests.cancel(key)
        assertTrue(fresh.isCancelled)
    }

    @Test fun repeatedPullsJoinUntilSourceChangesSupersedeTheOldRefresh() {
        val requests = FeedRequests()
        val key = FollowingTab.key
        val first = Job()
        requests.refresh(key) { first }
        requests.refresh(key) { error("Second pull restarted a loading feed") }
        requests.refresh(key) { error("Already refreshing") }
        assertTrue(first.isActive)
        requests.invalidate(key, FeedState(loading = true))
        assertTrue(first.isCancelled)
        val changed = Job()
        requests.refresh(key) { changed }
        requests.clear()
        assertTrue(changed.isCancelled)
    }

    @Test fun aPullAfterFirstDrawKeepsTheSlowerHostAliveUntilItDeliversItsCursor() {
        val requests = FeedRequests()
        val job = Job()
        val key = FollowingTab.key
        requests.refresh(key) { job }
        val run = FeedRefresh(1)
        val first = Post("first", Network.Mastodon, "Lan", "@lan", null, Epoch, "Fast")
        val other = first.copy(id = "second", text = "Slow")
        var feed = run.arrive(FeedState(loading = true, version = 1), listOf(first), setOf(first.id), 10)
        feed = run.sourceDone(feed, "one", "a")
        assertFalse(feed.loading)
        requests.refresh(key) { error("Pull replaced the unfinished second host") }
        assertTrue(job.isActive)
        feed = run.arrive(feed, listOf(other), setOf(other.id), 50)
        feed = run.sourceDone(feed, "two", "b")
        assertEquals(listOf(first, other), feed.posts)
        assertEquals(mapOf("one" to "a", "two" to "b"), feed.next)
        job.complete()
        val next = Job()
        requests.refresh(key) { next }
        requests.clear()
        assertTrue(next.isCancelled)
    }

    @Test fun changingDeviceFollowsDropsStaleRowsAndCursorsOnlyInAffectedFeeds() {
        val requests = FeedRequests()
        val unrelated = Job()
        requests.refresh(AllTab.key) { unrelated }
        assertEquals(setOf(FollowingTab, ForYouTab), deviceFollowTabs.toSet())
        val post = Post("id", Network.Mastodon, "Lan", "@lan", null, Epoch, "Repost")
        val source = "local:mastodon:old.example"
        val before = FeedState(posts = listOf(post), version = 7, loading = true, next = mapOf(source to "cursor"),
            pageFailures = mapOf(source to "offline"), consumedCursors = mapOf(source to setOf("old")))
        for (tab in deviceFollowTabs) {
            val old = FeedRefresh(before.version)
            val loading = Job()
            val paging = Job()
            val widening = Job()
            requests.refresh(tab.key) { loading }
            requests.paging[tab.key] = paging
            requests.widening[tab.key] = widening
            val after = requests.invalidate(tab.key, before)
            assertTrue(listOf(loading, paging, widening).all { it.isCancelled })
            assertEquals(FeedState(version = 8), after)
            assertEquals(after, old.arrive(after, listOf(post), setOf(post.id), 100))
            assertEquals(after, old.sourceDone(after, source, "stale"))
        }
        assertTrue(unrelated.isActive)
        requests.clear()
    }

    @Test fun savedRowsCannotComeBackAfterUnfollowEvenOnAnOfflineRestart() {
        fun file(key: String, revision: Long) = feedFileName(key, 2L, "reader", revision)
        for (tab in deviceFollowTabs) {
            assertNotEquals(file(tab.key, 0), file(tab.key, 1))
            assertNotEquals(file(tab.key, 1), file(tab.key, 2))
        }
        for (other in listOf(AllTab.key, "custom:photos", "pinned")) assertEquals(file(other, 0), file(other, 2))
    }
}

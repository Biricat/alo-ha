package app.marumaru

import app.marumaru.model.Account
import app.marumaru.ui.state.FeedSnapshot
import app.marumaru.ui.state.FeedOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.state.FeedState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRestoreTest {
    @Test fun diskMayWinWhileWaitingForFirstResults() {
        assertTrue(FeedState().acceptsSavedPosts())
        assertTrue(FeedState(loading = true).acceptsSavedPosts())
        assertTrue(FeedState(loaded = true, errors = listOf("offline")).acceptsSavedPosts())
    }

    @Test fun lateDiskResultsCannotReplaceFreshOrIntentionallyEmptyFeeds() {
        val post = Post("fresh", Network.Mastodon, "Lee", "@lee", null, Epoch, "Hello")
        assertFalse(FeedState(loaded = true).acceptsSavedPosts())
        assertFalse(FeedState(posts = listOf(post), loading = true).acceptsSavedPosts())
        assertFalse(FeedState(posts = listOf(post), errors = listOf("offline")).acceptsSavedPosts())
    }

    private val account = Account(Network.Private, "example.invalid", "@lee", "secret-token")
    private val other = account.copy(handle = "@kai")
    private val owner = FeedOwner(listOf(account), 3L)
    private val first = Post("1", Network.Private, "Lee", "@lee", null, Epoch, "Members only")

    @Test fun offlineSnapshotIsBoundToTheFeedAndExactReaders() {
        val stored = FeedSnapshot.encode(owner, "following", 123L, listOf(first))
        assertFalse(stored.contains(account.token))
        assertEquals(listOf(first), FeedSnapshot.decode(owner, "following", stored)?.posts)
        assertEquals(123L, FeedSnapshot.decode(owner, "following", stored)?.updatedAt)
        assertNull(FeedSnapshot.decode(owner, "all", stored))
        for (changed in listOf(
            FeedOwner(listOf(other), 3L), FeedOwner(listOf(account, other), 3L),
            FeedOwner(emptyList(), 3L), FeedOwner(listOf(account), 4L),
            FeedOwner(listOf(account.copy(preferred = true)), 3L),
        )) assertNull(FeedSnapshot.decode(changed, "following", stored))
        val renewed = FeedOwner(listOf(account.copy(token = "refreshed")), 3L)
        assertEquals(first, FeedSnapshot.decode(renewed, "following", stored)?.posts?.single())
    }

    @Test fun editingTheSameCustomTabRejectsItsOldRowsAfterRestart() {
        val key = "custom|custom|same-id"
        val before = owner.copy(customRevision = "first")
        val after = owner.copy(customRevision = "edited")
        val saved = FeedSnapshot.encode(before, key, 123L, listOf(first))
        assertNull(FeedSnapshot.decode(after, key, saved))
        assertNull(FeedSnapshot.decode(after, key, FeedSnapshot.encode(owner, key, 123L, listOf(first))))
        assertEquals(first, FeedSnapshot.decode(before, key, saved)?.posts?.single())
    }

    @Test fun switchingPublicServersInvalidatesTheOldSnapshot() {
        val a = owner.copy(servers = mapOf("Mastodon" to "one.example"))
        val b = owner.copy(servers = mapOf("Mastodon" to "two.example"))
        val saved = FeedSnapshot.encode(a, "all", 123L, listOf(first.copy(network = Network.Mastodon)))
        assertNull(FeedSnapshot.decode(b, "all", saved))
        assertEquals("1", FeedSnapshot.decode(a, "all", saved)?.posts?.single()?.id)
    }

    @Test fun unownedDamagedAndEmptySnapshotsAreCacheMisses() {
        val empty = FeedSnapshot.encode(owner, "following", 123L, emptyList())
        for (data in listOf("[]", "{", empty, "null")) assertNull(FeedSnapshot.decode(owner, "following", data))
    }

    @Test fun onlyTheFirstSixtyCheckedPostsAreRetained() {
        val source = (1..120).map { first.copy(id = it.toString(), picturesPending = it < 5) }
        val saved = FeedSnapshot.encode(owner, "following", 123L, source)
        assertEquals(source.drop(4).take(60), FeedSnapshot.decode(owner, "following", saved)?.posts)
    }

    @Test fun enablingChecksRevisitsUncheckedSnapshotPhotosWithoutDroppingText() {
        val photo = first.copy(id = "2", media = listOf(Media("https://example.invalid/p.jpg", null, null)))
        val rows = listOf(first, photo)
        fun snapshot(checks: Boolean): FeedSnapshot {
            val saved = FeedSnapshot.encode(owner, "following", 123L, rows, checks)
            return requireNotNull(FeedSnapshot.decode(owner, "following", saved))
        }
        val previous = snapshot(false)
        assertEquals(rows, previous.restorePosts(false) { error("Checks are off") })
        val restored = previous.restorePosts(true) { posts ->
            posts.map { if (it.media.isEmpty()) it else it.copy(picturesPending = true) }
        }
        assertEquals(listOf(first, photo.copy(picturesPending = true)), restored)
        assertEquals(rows, snapshot(true).restorePosts(true) { error("Already checked") })
    }

    @Test fun privateAndFollowersOnlyRowsStayOutOfRecommendationsIncludingOlderSnapshots() {
        val public = first.copy(network = Network.Mastodon, id = "public")
        val restricted = public.copy(id = "followers", visibility = "private")
        val pool = listOf(first, restricted, public)
        val stored = FeedSnapshot.encode(owner, "foryou", 123L, pool)
        assertEquals(listOf(public), FeedSnapshot.decode(owner, "foryou", stored)?.posts)
        val previous = FeedSnapshot.encode(owner, "following", 123L, pool)
        assertEquals(pool, FeedSnapshot.decode(owner, "following", previous)?.posts)
        assertNull(FeedSnapshot.decode(owner, "foryou", previous.replace("following", "foryou")))
    }
}

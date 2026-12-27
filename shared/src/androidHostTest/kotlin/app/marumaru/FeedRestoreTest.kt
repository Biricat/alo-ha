package app.marumaru

import app.marumaru.model.Epoch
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
}

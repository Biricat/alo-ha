package app.marumaru

import app.marumaru.features.ProfileLinks
import app.marumaru.features.publicCopies
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.json
import app.marumaru.ui.state.FeedOwner
import app.marumaru.ui.state.FeedSnapshot
import app.marumaru.ui.state.FeedUpdates
import app.marumaru.ui.state.ForYouTab
import app.marumaru.ui.state.unreadCount
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NestedRecommendationTest {
    private val original = Post("original", Network.Mastodon, "Lee", "@lee", null, Epoch, "Text", visibility = "public")
    private val allowed = original.copy(id = "allowed", quoted = original)
    private val rows = listOf(
        original.copy(id = "quote", quoted = original.copy(visibility = "private")),
        original.copy(id = "reply", parent = original.copy(visibility = "followers")),
        original.copy(id = "nested", parent = original.copy(quoted = original.copy(network = Network.Private))),
        allowed,
    )

    @Test fun aPublicWrapperDoesNotMakeRestrictedContentEligible() {
        val updates = FeedUpdates()
        updates.offer(rows, emptyList(), emptySet(), ranked = true)
        assertEquals(listOf(allowed), updates.pending)
        assertEquals(1, publicCopies(rows, ProfileLinks()).unreadCount(emptySet(), emptySet()))
    }

    @Test fun cacheOmitsRestrictedEmbedsAndRejectsOldSnapshotsThatContainThem() {
        val owner = FeedOwner(emptyList(), 1L)
        val tab = ForYouTab.key
        val stored = FeedSnapshot.encode(owner, tab, 1L, rows)
        assertEquals(listOf(allowed), FeedSnapshot.decode(owner, tab, stored)?.posts)
        val old = json.encodeToString(FeedSnapshot(owner, tab, 1L, rows))
        assertNull(FeedSnapshot.decode(owner, tab, old))
    }
}

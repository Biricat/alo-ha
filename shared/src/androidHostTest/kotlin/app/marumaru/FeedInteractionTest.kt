package app.marumaru

import app.marumaru.features.Social
import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Reaction
import app.marumaru.model.Showcase
import app.marumaru.ui.screens.searchShowcases
import app.marumaru.ui.state.PostEdits
import app.marumaru.ui.state.withLemmyVote
import app.marumaru.ui.state.withLike
import app.marumaru.ui.state.withRepost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedInteractionTest {
    private val post = Post("p", Network.Bluesky, "a", "@pat", null, Epoch, "hi", appreciations = 0, forwards = 0)
    private fun PostEdits.tap(change: (Post) -> Post) = enqueue(PostEdits.Edit("a", change) { _, _ -> error("Unexpected network request") })

    @Test fun undoUsesConfirmedRecordAndDoesNotFlashTheOldLike() {
        val queue = PostEdits(post)
        queue.tap { it.withLike(true) }
        assertEquals(1, queue.visible.appreciations)
        queue.tap { it.withLike(false) }
        assertEquals(post, queue.visible)
        queue.finish(post.copy(likeRef = "record"))
        assertEquals("record", queue.confirmed.likeRef)
        assertTrue(queue.confirmed.liked)
        assertFalse(queue.visible.liked)
        queue.finish(post)
        assertEquals(post, queue.visible)
    }

    @Test fun failedLikeDoesNotUndoRepostOrTurnUnlikeIntoLike() {
        val queue = PostEdits(post)
        queue.tap { it.withLike(true) }
        queue.tap { it.withRepost(true) }
        queue.tap { it.withLike(false) }
        queue.finish(null)
        assertEquals(post.withRepost(true), queue.visible)
        queue.finish(post.copy(repostRef = "repost"))
        assertEquals(queue.confirmed, queue.visible)
        assertEquals("repost", queue.visible.repostRef)
    }

    @Test fun failedUpvoteThenDownvoteCountsOnce() {
        val p = post.copy(network = Network.Lemmy, upvotes = 0, downvotes = 0)
        val queue = PostEdits(p)
        queue.tap { it.withLemmyVote(1) }
        queue.tap { it.withLemmyVote(-1) }
        val expected = p.copy(disliked = true, downvotes = 1, appreciations = -1)
        assertEquals(expected, queue.visible)
        queue.finish(null)
        assertEquals(expected, queue.visible)
        queue.finish(p)
        assertEquals(expected, queue.visible)
    }

    @Test fun replacingAnEmojiLeavesOneReactionAndOneVote() {
        val p = post.copy(network = Network.Misskey, reactions = listOf(Reaction("A", 1, null, false)))
        val first = Social.withReaction(p, "A", true)
        val second = Social.withReaction(first, "B", true)
        assertEquals(1, second.appreciations)
        assertEquals("B", second.reactions.single { it.mine }.emoji)
        assertEquals(p, Social.withReaction(second, "B", false))
    }

    @Test fun hiddenCommunitiesCannotReappearUnderFeeds() {
        val group = Showcase(Network.Lemmy, "community", "id", "example.org", "art", "", null, "art@example.org")
        val hidden = group.copy(name = "muted@example.org")
        val feed = group.copy(network = Network.Bluesky, kind = "feed")
        val filter = FilterSpec(blockedCommunities = setOf(hidden.name))
        val (groups, feeds) = searchShowcases(listOf(hidden, group, feed, hidden.copy(kind = "group")), filter)
        assertEquals(listOf(group), groups)
        assertEquals(listOf(feed), feeds)
    }
}

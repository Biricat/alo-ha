package app.marumaru

import app.marumaru.features.ProfileLinks
import app.marumaru.features.publicCopies
import app.marumaru.model.Epoch
import app.marumaru.model.Layout
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.feedRows
import app.marumaru.ui.state.recommendationSkips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnreadRecommendationsTest {
    private fun post(id: String): Post {
        val url = "https://origin.example/@lea/$id"
        return Post(id, Network.Mastodon, "Lea", "@lea", null, Epoch, "Post $id",
            host = "origin.example", url = url, publicUri = url)
    }

    private fun relay(p: Post) = p.copy(
        id = "relay-${p.id}", network = Network.Misskey, host = "elsewhere.example", handle = "@lea@origin.example",
    )

    private fun skips(posts: List<Post>, shown: Set<String> = emptySet(), seen: Set<String> = emptySet()) =
        recommendationSkips(publicCopies(posts, ProfileLinks()), shown, seen)

    @Test fun noAdvanceIfEmptyAlreadyUnreadOrExhausted() {
        val page = listOf(post("a"), post("b"))
        assertTrue(skips(emptyList()).isEmpty())
        assertTrue(skips(page).isEmpty())
        assertTrue(skips(page, seen = setOf("b")).isEmpty())
        assertTrue(skips(page, shown = setOf("a"), seen = setOf("b")).isEmpty())
        assertTrue(skips(page.take(1), seen = setOf("a")).isEmpty())
    }

    @Test fun consumesReadRowsAcrossThePoolAndPreservesRankWithoutTouchingUnrelatedIds() {
        val page = listOf("a", "d", "b", "c").map(::post)
        val skip = skips(page, shown = setOf("a", "off-screen"), seen = setOf("b", "old"))
        assertEquals(setOf("a", "b"), skip)
        assertEquals(listOf("d", "c"), page.filterNot { it.id in skip }.map { it.id })
    }

    @Test fun seeingEitherSourceConsumesTheWholeGroupAndCannotManufactureAnUnreadRow() {
        val first = post("a")
        val copy = relay(first)
        val next = post("b")
        for (read in listOf(first.id, copy.id)) {
            assertTrue(skips(listOf(first, copy), seen = setOf(read)).isEmpty())
            val page = listOf(first, next, copy, relay(next))
            val skip = skips(page, shown = setOf(read))
            assertEquals(setOf(first.id, copy.id), skip)
            assertEquals(listOf(next, relay(next)), page.filterNot { it.id in skip })
        }
    }

    @Test fun protectedRowsAreNeitherPromotedNorDiscarded() {
        val p = post("guard")
        for (guard in listOf(
            p.copy(network = Network.Private), p.copy(visibility = "followers"),
            p.copy(picturesPending = true), p.copy(unchecked = true), p.copy(covered = true),
        )) {
            val seen = setOf("a", guard.id)
            assertTrue(skips(listOf(guard, post("b")), seen = seen).isEmpty())
            assertTrue(skips(listOf(post("a"), guard, post("b")), seen = seen).isEmpty())
            assertTrue(skips(listOf(post("a"), guard), seen = setOf("a")).isEmpty())
            assertEquals(setOf("a"), skips(listOf(post("a"), post("b"), guard), seen = seen))
        }
    }

    @Test fun onlyDisplayedIdsCanBeRemovedFromTheActualFeed() {
        val first = post("a")
        val hidden = relay(first)
        val pending = post("pending").copy(picturesPending = true)
        val all = listOf(pending, first, hidden, post("b"), post("c"))
        val visible = feedRows(all.filterNot { it.picturesPending }, Layout.Timeline, setOf(hidden.id), emptyMap())
        val skip = skips(visible, seen = setOf(first.id, pending.id, hidden.id))
        assertEquals(setOf(first.id), skip)
        assertEquals(listOf("pending", hidden.id, "b", "c"), all.filterNot { it.id in skip }.map { it.id })
    }
}

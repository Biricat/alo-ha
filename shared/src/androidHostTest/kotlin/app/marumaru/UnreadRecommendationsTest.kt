package app.marumaru

import app.marumaru.features.ProfileLinks
import app.marumaru.features.ReadPublicCopies
import app.marumaru.features.publicCopies
import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Layout
import app.marumaru.ui.state.FeedUpdates
import app.marumaru.ui.state.FeedRefresh
import app.marumaru.ui.state.FeedState
import app.marumaru.ui.state.distinctUpdates
import app.marumaru.ui.state.unreadCount
import app.marumaru.ui.state.visiblePool
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.feedRows
import app.marumaru.ui.state.interactionKey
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

    @Test fun aFastPublicCopyLeavesTheCurrentRowFirstUntilANewPostArrives() {
        val current = post("a")
        val copy = relay(current)
        val next = post("b")
        val profiles = ProfileLinks()
        val run = FeedRefresh(1, listOf(current))
        var state = FeedState(version = 1, posts = listOf(current), loading = true)
        fun deliver(p: Post) {
            val ready = distinctUpdates(state.posts, listOf(p), profiles, false, emptySet())
            state = run.arrive(state, listOf(p), ready.map { it.id }.toSet(), 10L)
        }
        deliver(copy)
        assertTrue(state.loading)
        assertEquals(listOf(current), publicCopies(state.posts, profiles).rows)
        deliver(next)
        assertTrue(!state.loading)
        assertEquals(listOf(next, current), publicCopies(state.posts, profiles).rows)
    }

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

    @Test fun aWholeScreenOfRelaysOrFilteredPostsCannotStarveTheNextUsableRow() {
        val first = post("a")
        val next = post("next")
        val relays = List(12) { relay(first).copy(id = "via-$it") }
        val hidden = List(12) { post("hidden-$it").copy(lang = "fr") }
        val updates = FeedUpdates()
        val filter = FilterSpec(hiddenLanguages = setOf("fr"))
        updates.offer(relays + hidden + next, listOf(first), emptySet(), ranked = true) { rows ->
            val visible = visiblePool(rows, filter, Layout.Timeline, emptySet(), emptyMap())
            distinctUpdates(listOf(first), visible, ProfileLinks(), ranked = true, emptySet())
        }
        assertEquals(listOf(next), updates.pending)
    }

    @Test fun countOnlyDistinctVisibleUnseenPublicRowsAfterAnEditOrDeletion() {
        val a = post("a")
        val b = post("b")
        val posts = listOf(a, relay(a), b, relay(b), post("hidden").copy(lang = "fr"), post("removed"), post("c"),
            post("pending").copy(picturesPending = true), post("covered").copy(covered = true),
            post("members").copy(network = Network.Private), post("restricted").copy(visibility = "private"))
        val rows = visiblePool(posts, FilterSpec(hiddenLanguages = setOf("fr")), Layout.Timeline,
            setOf("removed"), mapOf(post("hidden").interactionKey to post("hidden").copy(liked = true)))
        val pool = publicCopies(rows, ProfileLinks())
        assertEquals(3, pool.unreadCount(emptySet(), emptySet()))
        assertEquals(1, pool.unreadCount(setOf("a"), setOf(relay(b).id)))
        assertEquals(listOf(b, post("c")), distinctUpdates(emptyList(), rows, ProfileLinks(), true, setOf("a")))
    }

    @Test fun laterHostsCannotRestoreAReadCopyAfterItsRepresentativeLeavesTheFeed() {
        val first = post("a")
        val copy = relay(first)
        val next = post("b")
        val profiles = ProfileLinks()
        for (batches in listOf(listOf(listOf(copy), listOf(next)), listOf(listOf(next), listOf(copy)), listOf(listOf(copy, next)))) {
            val history = ReadPublicCopies()
            val staged = FeedUpdates()
            staged.offer(listOf(first, copy), emptyList(), emptySet(), ranked = true) {
                distinctUpdates(emptyList(), it, profiles, true, emptySet())
            }
            assertEquals(listOf(first), staged.pending)
            assertTrue(history.readIds(listOf(copy), profiles).isEmpty())
            history.remember(first)
            val run = FeedRefresh(2, staged.pending, keepIfEmpty = true)
            var state = FeedState(version = 2, posts = staged.pending, loading = true)
            for (page in batches) {
                val read = history.readIds(page, profiles)
                val fresh = page.filterNot { it.id in read }
                val ready = distinctUpdates(state.posts, fresh, profiles, true, emptySet())
                state = run.arrive(state, fresh, ready.map { it.id }.toSet(), 10) { it.id != first.id }
            }
            assertEquals(listOf(next), run.finish(state, 20).posts)
            assertEquals(setOf(copy.id), history.readIds(listOf(copy, next), profiles))
            history.clear()
            assertTrue(history.readIds(listOf(copy), profiles).isEmpty())
        }
    }

    @Test fun historyRespectsAuthorLinksVisibilityAndTheRecentWindow() {
        val history = ReadPublicCopies()
        val profiles = ProfileLinks()
        val first = post("a")
        val copy = relay(first)
        val credited = post("b").copy(text = "Cross-posted from " + first.url)
        val unrelated = listOf(credited.copy(id = "other", handle = "@stranger"),
            copy.copy(id = "cw", cw = "Sensitive"), copy.copy(id = "reply", isReply = true))
        history.remember(first)
        assertEquals(setOf(copy.id, credited.id), history.readIds(listOf(copy, credited) + unrelated, profiles))
        repeat(96) { history.remember(post("new-$it")) }
        assertTrue(history.readIds(listOf(copy), profiles).isEmpty())
    }

    @Test fun anAlternateCopyCannotReturnAfterAdvancingPastItsRepresentative() {
        val a = post("a")
        val b = post("b")
        val seen = mutableSetOf(a.id)
        val page = listOf(a, relay(a), b)
        seen += skips(page, seen = seen)
        val updates = FeedUpdates()
        updates.offer(listOf(relay(a), post("c")), listOf(b), seen, ranked = true)
        assertEquals(listOf(post("c")), updates.pending)
    }
}

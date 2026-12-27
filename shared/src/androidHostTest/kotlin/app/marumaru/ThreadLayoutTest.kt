package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.ReplySort
import app.marumaru.model.pickComments
import app.marumaru.model.sortReplies
import app.marumaru.ui.screens.Lines
import app.marumaru.ui.screens.ReplyBudget
import app.marumaru.ui.screens.displayedReplies
import app.marumaru.ui.screens.answeredReplies
import app.marumaru.ui.screens.commentRows
import app.marumaru.ui.screens.threadLines
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadLayoutTest {
    private fun post(id: Int) = Post("$id", Network.Mastodon, "User $id", "@$id", null, Epoch, "reply")

    @Test fun flatMatchesKeepTheirParentHandleWithoutRestoringHiddenBranches() {
        val branch = listOf(
            post(1) to 1, post(2) to 2, post(3).copy(topics = setOf("art")) to 3,
            post(4) to 1, post(5).copy(topics = setOf("art")) to 2,
        )
        val shown = pickComments(branch, FilterSpec(), mapOf("4" to "hidden"), false, setOf("art"))
        val (child, level) = displayedReplies(branch, shown, true).single()
        assertEquals("3", child.id)
        assertEquals("@2", child.replyingTo)
        assertEquals(0, level)
    }

    @Test fun twoPagesWithoutVisibleRowsRequireAnExplicitRead() {
        val budget = ReplyBudget()
        assertTrue(!budget.needsTap(0))
        budget.accepted(0, manual = false)
        assertTrue(!budget.needsTap(0))
        budget.accepted(0, manual = false)
        assertTrue(budget.needsTap(0))
        budget.accepted(0, manual = true)
        assertTrue(!budget.needsTap(0))
        budget.accepted(0, manual = false)
        assertTrue(!budget.needsTap(1))
    }

    // Reference definitions using the original searches. Keep them on short lists.
    private fun parents(input: List<Pair<Post, Int>>) = input.mapIndexed { i, (p, d) ->
        val parent = if (d <= 1) null else input.take(i).lastOrNull { it.second == d - 1 }?.first
        p.copy(replyingTo = parent?.handle) to (d - 1).coerceIn(0, 3)
    }

    private fun lines(levels: List<Int>) = levels.mapIndexed { i, level ->
        val through = (0 until level).filter { j -> levels.drop(i + 1).firstOrNull { it <= j + 1 } == j + 1 }
        Lines((levels.getOrNull(i + 1) ?: 0) > level, through.toSet())
    }

    @Test fun parentLabelsFoldsAndConnectorsMatchOnPartialAndCompleteThreads() {
        val random = Random(131)
        repeat(80) {
            var depth = 1
            val replies = List(48) { i ->
                if (i > 0) depth = random.nextInt(1, depth + 2)
                post(i).copy(replyingTo = "@old") to depth
            }
            for (page in listOf(replies.take(21), replies)) {
                val old = parents(page)
                val current = answeredReplies(page)
                assertEquals(old, current)
                for (opened in listOf(emptySet(), page.map { "more:" + it.first.id }.toSet())) {
                    val rows = commentRows(current, opened)
                    assertEquals(commentRows(old, opened), rows)
                    val levels = rows.map { it.level }
                    assertEquals(lines(levels), threadLines(levels))
                }
            }
        }
        assertTrue(threadLines(emptyList()).isEmpty())
    }

    @Test fun filteredBranchesDoNotChangeTheNextSiblingOrItsFoldKey() {
        val replies = listOf(post(1) to 1, post(2) to 2, post(3) to 3, post(4) to 2, post(5) to 3)
        val shown = pickComments(replies, FilterSpec(), mapOf("2" to "muted"), false, emptySet())
        val answered = answeredReplies(shown.list)
        assertEquals(listOf(null, "@1", "@4"), answered.map { it.first.replyingTo })
        assertEquals(listOf("down:1", "down:4", "more:4"), commentRows(answered, emptySet()).map { it.key })
        assertEquals(listOf("down:1", "down:4", "down:5"), commentRows(answered, setOf("more:4")).map { it.key })
    }

    @Test fun sortedSiblingsKeepTheirSubtreesAndStableTies() {
        val replies = listOf(
            post(1) to 1, post(2) to 2, post(3) to 3, post(4).copy(appreciations = 1) to 2,
            post(5).copy(appreciations = 5) to 1, post(6) to 2, post(7) to 1,
        )
        assertEquals(listOf("5", "6", "1", "4", "2", "3", "7"), sortReplies(replies, ReplySort.Liked).map { it.first.id })
        assertEquals(replies, sortReplies(replies, ReplySort.Newest))
        assertEquals(replies, sortReplies(replies, ReplySort.Top))
    }

    @Test fun deeplyNestedRepliesRetainTheActualParentBeyondTheIndentLimit() {
        val chain = List(10_000) { post(it) to it + 1 }
        val sorted = sortReplies(chain, ReplySort.Liked)
        assertEquals(chain, sorted)
        val answers = answeredReplies(sorted)
        assertEquals("@9998", answers.last().first.replyingTo)
        assertEquals(3, answers.last().second)
        assertEquals(9998, commentRows(answers, emptySet()).last().hidden.size)
    }

    /** Count input reads so the regression check doesn't depend on machine speed or JIT warmup. */
    private class Counted<T>(val values: List<T>) : AbstractList<T>() {
        var reads = 0
        override val size get() = values.size
        override fun get(index: Int): T {
            reads++
            return values[index]
        }
    }

    @Test fun openingWideAndNestedThreadsUsesLinearInputReads() {
        for (size in listOf(250, 500, 1000)) {
            for (nested in listOf(false, true)) {
                val replies = Counted(List(size) { i -> post(i) to if (nested || i == 0) i + 1 else 2 })
                val answered = answeredReplies(replies)
                val levels = Counted(answered.map { it.second })
                assertEquals(size, threadLines(levels).size)
                assertTrue(replies.reads <= 2 * size)
                assertTrue(levels.reads <= 2 * size)
            }
        }
    }
}

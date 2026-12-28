package app.marumaru

import app.marumaru.features.Thread
import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.pickComments
import app.marumaru.ui.state.ReplyPage
import app.marumaru.ui.state.appendReplyPage
import app.marumaru.ui.state.retainReplyTail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReplyPagesTest {
    private fun post(id: String) = Post(id, Network.Loops, id, "@$id", null, Epoch, "Text $id",
        host = "a.example", via = "reader")
    private val root = post("root")
    private val a = post("a")
    private val b = post("b")
    private val thread = Thread(emptyList(), root, listOf(a to 1, b to 1), "second")

    @Test fun overlappingParentKeepsItsNewChildrenInsideTheMutedBranch() {
        val current = a.copy(liked = true, imageLabels = listOf("shore"), text = "Muted")
        val child = post("child")
        val newer = post("new")
        val before = thread.copy(replies = listOf(current to 1, child to 2, b to 1))
        val page = ReplyPage(root, "second", listOf(a to 1, child to 2, newer to 3, newer to 3, post("last") to 2), "third")
        val merged = before.appendReplyPage(page)
        assertEquals(listOf(current to 1, child to 2, newer to 3, post("last") to 2, b to 1), merged.replies)
        assertSame(current, merged.replies.first().first)
        val filter = FilterSpec(muted = listOf("muted"))
        assertEquals(listOf(b to 1), pickComments(merged.replies, filter, emptyMap(), false, emptySet()).list)
        assertEquals("third", merged.next)
        assertSame(merged, merged.appendReplyPage(page))
    }

    @Test fun aRepeatedNestedParentAtTheStartOfAPageCanAnchorNewChildren() {
        val child = post("child")
        val before = thread.copy(replies = listOf(a to 1, child to 2, b to 1))
        val rows = listOf(child to 2, post("grandchild") to 3)
        val merged = before.appendReplyPage(ReplyPage(root, "second", rows, null))
        assertEquals(listOf(a to 1, child to 2, post("grandchild") to 3, b to 1), merged.replies)
    }

    @Test fun missingDeletedAndConflictingParentsDoNotAdoptOrphanedChildren() {
        val before = thread.copy(replies = listOf(a to 1, post("child") to 2, b to 1))
        val page = ReplyPage(root, "second", listOf(
            post("orphan") to 2, a to 1, post("deleted") to 2, post("under-deleted") to 3,
            b to 1, post("child") to 2, post("wrong-parent") to 3, post("valid") to 2,
        ), "third")
        val merged = before.appendReplyPage(page, deleted = setOf("deleted"))
        assertEquals(before.replies + (post("valid") to 2), merged.replies)
    }

    @Test fun advancingHiddenPageSurvivesButRepeatsAndCyclesStop() {
        val hidden = ReplyPage(root, "second", emptyList(), "third")
        val after = thread.appendReplyPage(hidden)
        assertEquals(thread.replies, after.replies)
        assertEquals("third", after.next)
        val removed = hidden.copy(rows = listOf(post("gone") to 1))
        assertEquals("third", thread.appendReplyPage(removed, deleted = setOf("gone")).next)
        assertNull(thread.appendReplyPage(hidden.copy(rows = thread.replies)).next)
        assertNull(thread.appendReplyPage(hidden.copy(next = "second")).next)
        val final = after.appendReplyPage(ReplyPage(root, "third", listOf(post("last") to 1), "second"), setOf("second"))
        assertNull(final.next)
        assertEquals("last", final.replies.last().first.id)
    }

    @Test fun refreshedPageKeepsTheLoadedTailButNotDeletedSubtrees() {
        val deep = post("deep")
        val previous = thread.copy(replies = listOf(a to 1, deep to 2, b to 1, post("hidden") to 2, post("tail") to 1), next = "fourth")
        val changed = a.copy(text = "Edited")
        val refreshed = thread.copy(replies = listOf(post("new") to 1, changed to 1, b to 1))
        val kept = refreshed.retainReplyTail(previous, setOf(a.id, b.id), setOf(b.id))
        assertEquals(listOf(post("new") to 1, changed to 1, deep to 2, post("tail") to 1), kept.replies)
        assertSame(deep, kept.replies[2].first)
        assertEquals("fourth", kept.next)
        assertNull(refreshed.retainReplyTail(previous.copy(next = null), setOf(a.id, b.id)).next)
        assertEquals(listOf(a to 1), thread.retainReplyTail(null, emptySet(), setOf(b.id)).replies)
    }

    @Test fun anotherFocusHostOrReaderCannotSupplyAnOldTailOrPage() {
        for (wrong in listOf(post("other"), root.copy(host = "b.example"), root.copy(via = null), root.copy(via = "other"))) {
            val previous = thread.copy(focus = wrong, replies = listOf(post("private") to 1))
            assertSame(thread, thread.retainReplyTail(previous, setOf(a.id, b.id)))
            assertSame(thread, thread.appendReplyPage(ReplyPage(wrong, "second", previous.replies, "third")))
        }
    }
}

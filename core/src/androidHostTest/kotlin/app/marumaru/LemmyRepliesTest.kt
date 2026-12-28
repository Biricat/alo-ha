package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.pickComments
import app.marumaru.net.json
import app.marumaru.networks.lemmy.lemmyReplies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LemmyRepliesTest {
    private val focus = Post("lemmy:10", Network.Lemmy, "Kai", "@kai", null, Epoch, "Discussion",
        nativeId = "10", host = "forum.example", via = "reader")

    private fun row(path: String, text: String = "Reply") = json.parseToJsonElement(
        """{"comment":{"id":${path.substringAfterLast('.')},"path":"$path","post_id":10,
            "content":"$text","ap_id":"https://forum.example/comment/$path"},
            "creator":{"name":"lan","actor_id":"https://forum.example/u/lan"}}""",
    )

    @Test fun aPostAndACommentMayHaveTheSameNumericId() {
        val rows = lemmyReplies(focus, listOf(row("0.10"), row("0.10.11"), row("0.20")))
        assertEquals(listOf("10" to 1, "11" to 2, "20" to 1), rows.map { it.first.nativeId to it.second })
    }

    @Test fun leadingDescendantsKeepTheirMutedParentEvenAfterAnotherRoot() {
        val first = lemmyReplies(focus, listOf(row("0.10", "Muted"), row("0.20")))
        val next = lemmyReplies(focus, listOf(row("0.10.11"), row("0.10.12"), row("0.30")), first)
        assertEquals(listOf("10" to 1, "11" to 2, "12" to 2, "30" to 1), next.map { it.first.nativeId to it.second })
        assertSame(first.first().first, next.first().first)
        val shown = pickComments(next, FilterSpec(muted = listOf("muted")), emptyMap(), false, emptySet())
        assertEquals(listOf("30"), shown.list.map { it.first.nativeId })
    }

    @Test fun focusedCommentNeedNotAppearAgainToSetTheCorrectDepth() {
        val parent = lemmyReplies(focus, listOf(row("0.12"))).single().first
        val first = lemmyReplies(parent, listOf(row("0.12"), row("0.12.14"), row("0.12.15")))
        val next = lemmyReplies(parent, listOf(row("0.12.14.16"), row("0.13.17")), first)
        assertEquals(listOf("14" to 1, "16" to 2), next.map { it.first.nativeId to it.second })
    }

    @Test fun unresolvedOrConflictingPathsNeverBorrowAnotherReaderOrBranch() {
        val first = lemmyReplies(focus, listOf(row("0.10"), row("0.10.11"), row("0.20")))
        assertTrue(lemmyReplies(focus, listOf(row("0.90.92"), row("0.20.11.13")), first).isEmpty())
        for (other in listOf(focus.copy(via = "other"), focus.copy(host = "other.example"))) {
            assertTrue(lemmyReplies(other, listOf(row("0.10.99")), first).isEmpty())
        }
    }
}

package app.marumaru

import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.pickComments
import app.marumaru.net.list
import app.marumaru.net.time
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class CommentsTest {
    private fun reply(id: String, text: String = "hi", pending: Boolean = false) =
        Post(id, Network.Mastodon, id, "@$id@x.org", null, Instant.EPOCH, text, picturesPending = pending)

    private fun shown(vararg r: Pair<Post, Int>, filter: FilterSpec = FilterSpec()) =
        pickComments(r.toList(), filter, emptyMap(), showRuled = false, picked = emptySet()).list.map { it.first.id to it.second }

    @Test fun replyBeingCheckedHoldsBackItsReplies() {
        // b answers a; while a's pictures are checked, b must not show under the comment above a.
        assertEquals(listOf("top" to 1, "c" to 1), shown(reply("top") to 1, reply("a", pending = true) to 2, reply("b") to 3, reply("c") to 1))
    }

    @Test fun filteredReplyTakesItsRepliesWithIt() {
        val f = FilterSpec(muted = listOf("spoiler"))
        assertEquals(listOf("top" to 1, "c" to 2), shown(reply("top") to 1, reply("a", "a spoiler") to 2, reply("b") to 3, reply("c") to 2, filter = f))
    }
}

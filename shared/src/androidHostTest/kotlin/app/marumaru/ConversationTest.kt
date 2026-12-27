package app.marumaru

import app.marumaru.features.Thread
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.Conversation
import app.marumaru.ui.state.ReplyPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationTest {
    private fun post(id: String) = Post(id, Network.PeerTube, id, "@$id", null, Epoch, id)
    private val root = post("root")
    private val first = Thread(emptyList(), root, listOf(post("a") to 1, post("b") to 1), "30")
    private var current = first
    private val more = ReplyPage(root, "30", listOf(post("a") to 1, post("child") to 2, post("tail") to 1), "60")

    private fun conversation(read: suspend (Thread) -> ReplyPage = { more }) =
        Conversation({ current }, { emptyList() }, { emptyList() }, read, { emptySet() })

    private fun Conversation.rows() = result!!.getOrThrow().replies.map { it.first.id }

    @Test fun terminalReloadRemovesModeratedBranchesAndEarlierPages() = runBlocking {
        val reader = conversation()
        reader.reload(root)
        reader.more(first, 2, false)
        assertEquals(listOf("a", "child", "b", "tail"), reader.rows())
        current = first.copy(replies = listOf(post("b") to 1), next = null)
        reader.reload(root)
        assertEquals(listOf("b"), reader.rows())
        assertNull(reader.result!!.getOrThrow().next)
        current = first
        reader.reload(root)
        reader.more(first, 2, false)
        assertEquals("60", reader.result!!.getOrThrow().next)
    }

    @Test fun refreshedPageOmitsOldParentAndItsDescendantsButKeepsUnrelatedTail() = runBlocking {
        val reader = conversation()
        reader.reload(root)
        reader.more(first, 2, false)
        current = first.copy(replies = listOf(post("b") to 1))
        reader.reload(root)
        assertEquals(listOf("b", "tail"), reader.rows())
        current = current.copy(next = "new-boundary")
        reader.reload(root)
        assertEquals(listOf("b"), reader.rows())
        assertEquals("new-boundary", reader.result!!.getOrThrow().next)
    }

    @Test fun inFlightReadCannotRestoreAParentAtTheSameOffsetAfterReload() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val delayed = CompletableDeferred<ReplyPage>()
        val reader = conversation { started.complete(Unit); delayed.await() }
        reader.reload(root)
        val read = launch { reader.more(first, 2, false) }
        started.await()
        current = first.copy(replies = listOf(post("b") to 1))
        reader.reload(root)
        delayed.complete(more)
        read.join()
        assertEquals(listOf("b"), reader.rows())
    }

    @Test fun failedRefreshResumesTheInterruptedPictureCheck() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val photo = post("photo").copy(picturesPending = true)
        var loads = 0
        val reader = Conversation(
            fetch = {
                check(++loads == 1)
                first.copy(replies = listOf(photo to 1))
            },
            label = { emptyList() },
            pictures = {
                if (started.complete(Unit)) awaitCancellation()
                listOf(photo.copy(picturesPending = false))
            },
            readPage = { error("unexpected") },
            deleted = { emptySet() },
        )
        val original = launch { reader.reload(root) }
        started.await()
        original.cancelAndJoin()
        reader.reload(root)
        assertEquals(2, loads)
        assertFalse(reader.result!!.getOrThrow().replies.single().first.picturesPending)
    }
}

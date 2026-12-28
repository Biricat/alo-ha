package app.marumaru

import app.marumaru.ui.state.DraftGrants
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.DraftStorage
import app.marumaru.ui.state.SavedDraft
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DraftGrantsTest {
    private val photo = "content://picker/1"
    private val movie = "content://picker/2"
    private val draft = SavedDraft("text", photos = listOf(DraftPhoto(photo)))
    private val calls = mutableListOf<String>()
    private var owned = emptySet<String>()
    private var disk: String? = null
    private var fail = false

    private fun open(flush: suspend () -> Unit = {}) = DraftStorage(
        read = { disk },
        write = { value, _ -> check(!fail); disk = value },
        grants = DraftGrants(
            owned, take = { calls += "+$it"; it != movie },
            release = { calls += "-$it" }, remember = { owned = it },
        ),
        flush = flush,
    )

    @Test fun neverReleasesOtherGrantsOrClaimsTheSameImageTwice() {
        val store = open()
        store.restore()
        val second = draft.copy(savedAt = 2, video = movie)
        store.save(listOf(draft, second))
        store.save(listOf(second), commit = true)
        assertEquals(listOf("+$photo", "+$movie"), calls)
        assertEquals(setOf(photo), owned)
        store.preserveUndo(second)
        store.save(emptyList(), commit = true)
        assertEquals(setOf(photo), owned)
        store.preserveUndo(null)
        assertEquals(listOf("+$photo", "+$movie", "-$photo"), calls)
        assertTrue(owned.isEmpty())
    }

    @Test fun unconfirmedRemovalKeepsAccessUntilAColdRestore() {
        val store = open()
        store.restore()
        store.save(listOf(draft))
        fail = true
        assertTrue(runCatching { store.save(emptyList(), commit = true) }.isFailure)
        runBlocking { store.flush() }
        assertEquals(setOf(photo), owned)
        val next = open()
        assertEquals(listOf(draft), next.restore())
        fail = false
        next.save(emptyList())
        assertEquals(setOf(photo), owned)
        assertTrue(open().restore().isEmpty())
        assertTrue(owned.isEmpty())
    }

    @Test fun aFlushCannotReleaseMediaForANewerPendingWrite() = runBlocking {
        lateinit var store: DraftStorage
        var race = true
        store = open { if (race) store.save(emptyList()) }
        store.restore()
        store.save(listOf(draft))
        store.flush()
        assertEquals(setOf(photo), owned)
        race = false
        store.flush()
        assertTrue(owned.isEmpty())
    }

    @Test fun selectingTheSamePhotoAgainRechecksAnExternallyRevokedGrant() {
        val store = open()
        store.restore()
        store.save(listOf(draft))
        open().apply {
            restore()
            picked(photo)
            save(listOf(draft.copy(text = "edited")))
        }
        assertEquals(listOf("+$photo", "+$photo"), calls)
        assertEquals(setOf(photo), owned)
    }

    @Test fun failedFlushAndCorruptIndexKeepGrants() {
        val store = open { error("disk full") }
        store.restore()
        store.save(listOf(draft))
        store.save(emptyList())
        assertTrue(runCatching { runBlocking { store.flush() } }.isFailure)
        disk = "{"
        assertTrue(runCatching { open().restore() }.isFailure)
        assertEquals(setOf(photo), owned)
    }
}

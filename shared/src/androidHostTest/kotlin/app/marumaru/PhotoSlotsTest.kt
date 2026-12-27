package app.marumaru

import app.marumaru.features.Draft
import app.marumaru.features.ImageAttachment
import app.marumaru.features.PostOptions
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.ui.screens.photoSlots
import app.marumaru.ui.screens.draftAutosave
import app.marumaru.ui.platform.PickedFile
import app.marumaru.ui.platform.PickerImport
import app.marumaru.ui.platform.withinLimit
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.SavedDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoSlotsTest {
    private val standard = Account(Network.Bluesky, "one.invalid", "@kai", "")
    private val single = standard.copy(network = Network.Hubzilla)
    private val noPhotos = standard.copy(network = Network.Nostr)

    @Test fun smallestLimitAppliesToEverySelection() {
        assertEquals(4, photoSlots(listOf(standard), false, 0))
        assertEquals(1, photoSlots(listOf(standard), false, 3))
        assertEquals(0, photoSlots(listOf(standard), false, 4))
        assertEquals(1, photoSlots(listOf(standard, single), false, 0))
        assertEquals(0, photoSlots(listOf(noPhotos, standard), false, 0))
        assertEquals(0, photoSlots(listOf(standard.copy(network = Network.Private)), true, 0))
    }

    @Test fun lateAndPartialCopiesRespectTapOrderAndOnlyOverflowIsDiscarded() {
        val removed = mutableListOf<String>()
        var kept = emptyList<PickedFile>()
        val batch = PickerImport(4, { removed += it }) { kept = it.withinLimit(2) }
        batch.received(3, "fourth")
        batch.received(2, "third")
        batch.received(1, null)
        assertEquals(emptyList<PickedFile>(), kept)
        batch.received(0, "first")
        assertEquals(listOf("first", "third"), kept.map { it.ref })
        batch.cancel()
        kept.forEach { it.discardCopy() }
        assertEquals(listOf("fourth"), removed)
    }

    @Test fun cancellingRemovesCompletedAndLateCopiesWithoutSendingAnyToTheDraft() {
        val removed = mutableListOf<String>()
        val batch = PickerImport(3, { removed += it }) { error("Cancelled selection was delivered") }
        var stops = 0
        batch.onCancel { stops++ }
        batch.received(1, "finished")
        batch.cancel()
        batch.cancel()
        batch.received(0, "late")
        batch.received(2, null)
        assertEquals(1, stops)
        assertEquals(listOf("finished", "late"), removed)
    }

    @Test fun noRoomReleasesEveryNewCopyWithoutTouchingProviderFiles() {
        val discarded = mutableListOf<String>()
        val files = listOf(PickedFile("local") { discarded += "local" }, PickedFile("content://provider/item"))
        assertEquals(emptyList<PickedFile>(), files.withinLimit(0))
        assertEquals(listOf("local"), discarded)
    }

    @Test fun aPauseBeforeRecompositionKeepsTheJustImportedFiles() {
        val initial = SavedDraft("@kai ", savedAt = 1)
        var live: SavedDraft? = initial
        var saved: SavedDraft? = null
        val keep = draftAutosave(initial.text, { live }, { saved = it }, { saved = null })
        val batch = PickerImport(1, { error("Accepted photo removed") }) { files ->
            live = initial.copy(photos = files.map { DraftPhoto(it.ref, "Wave") })
            keep()
        }
        batch.received(0, "photo")
        keep() // The same callback can run again on pause before composition observes the change.
        assertEquals(listOf(DraftPhoto("photo", "Wave")), saved?.photos)
        live = initial.copy(video = "movie", parts = listOf("Part two"))
        keep()
        assertEquals(live, saved)
        live = null // Sent or discarded while a delayed save was pending.
        keep()
        assertEquals("movie", saved?.video)
        live = initial
        keep()
        assertNull(saved)
    }

    @Test fun recheckBeforeAddingToARestoredDraft() {
        val original = listOf(DraftPhoto("a", "Beach"), DraftPhoto("b", "Waves"))
        val draft = SavedDraft("Hello", photos = original)
        var limit = 4
        fun slots() = photoSlots(listOf(standard), true, draft.photos.size) { _, replying -> if (replying) limit else 4 }
        assertEquals(2, slots())
        limit = 3
        val discarded = mutableListOf<String>()
        val selection = listOf("c", "d").map { ref -> PickedFile(ref) { discarded += ref } }
        val result = selection.withinLimit(slots()).map { DraftPhoto(it.ref) }
        assertEquals(listOf("d"), discarded)
        assertEquals(listOf(DraftPhoto("c")), result)
        assertEquals(0, photoSlots(listOf(single), false, draft.photos.size))
        assertNotNull(PostOptions.blocker(single, Draft(draft.text, images = draft.photos.map { ImageAttachment(ByteArray(0), it.alt) })))
        assertEquals(original, draft.photos)
    }
}

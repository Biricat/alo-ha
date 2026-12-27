package app.marumaru

import app.marumaru.features.Draft
import app.marumaru.features.ImageAttachment
import app.marumaru.features.PostOptions
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.ui.screens.photoSlots
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.SavedDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

    @Test fun recheckBeforeAddingToARestoredDraft() {
        val original = listOf(DraftPhoto("a", "Beach"), DraftPhoto("b", "Waves"))
        val draft = SavedDraft("Hello", photos = original)
        var limit = 4
        fun slots() = photoSlots(listOf(standard), true, draft.photos.size) { _, replying -> if (replying) limit else 4 }
        assertEquals(2, slots())
        limit = 3
        val result = listOf(DraftPhoto("c"), DraftPhoto("d")).take(slots())
        assertEquals(listOf(DraftPhoto("c")), result)
        assertEquals(0, photoSlots(listOf(single), false, draft.photos.size))
        assertNotNull(PostOptions.blocker(single, Draft(draft.text, images = draft.photos.map { ImageAttachment(ByteArray(0), it.alt) })))
        assertEquals(original, draft.photos)
    }
}

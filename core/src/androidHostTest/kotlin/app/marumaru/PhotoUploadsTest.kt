package app.marumaru

import app.marumaru.features.ImageAttachment
import app.marumaru.features.PhotoUploads
import app.marumaru.features.Sources
import app.marumaru.features.UploadStopped
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.net.HttpError
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class PhotoUploadsTest {
    private val mira = Account(Network.Mastodon, "example.invalid", "@mira", "first")
    private val photos = (1..3).map { ImageAttachment(byteArrayOf(it.toByte()), "Photo $it") }

    @Test fun retryOnlyTheFailedAndUnsentFilesInOrder() {
        val batch = PhotoUploads()
        val calls = mutableListOf<Int>()
        fun prepare() = batch.prepare(mira, photos) {
            val index = batch.progress.value!!.index
            calls += index
            if (calls.size == 2) error("connection lost")
            JsonPrimitive(it.alt)
        }
        assertTrue(runCatching { prepare() }.isFailure)
        assertEquals(2, batch.progress.value?.index)
        batch.restart()
        assertEquals(photos.map { JsonPrimitive(it.alt) }, prepare())
        assertEquals(listOf(1, 2, 2, 3), calls)
        assertNull(batch.progress.value)
    }

    @Test fun cancelDuringLastUploadPreventsPublishing() {
        val batch = PhotoUploads()
        var posts = 0
        val result = runCatching {
            batch.prepare(mira, photos) {
                if (it == photos.last()) batch.cancel()
                JsonPrimitive(it.alt)
            }
            posts++
        }
        assertTrue(result.exceptionOrNull() is UploadStopped)
        assertEquals(0, posts)
        assertTrue(runCatching { batch.checkActive() }.isFailure)
        batch.restart()
        assertEquals(3, batch.prepare(mira, photos) { error("uploaded twice") }.size)
    }

    @Test fun signOutDuringAnExpiredRequestStopsRenewalAndReplay() {
        val batch = PhotoUploads()
        val author = mira.copy(network = Network.PeerTube, refresh = "fixture")
        var requests = 0
        assertThrows(UploadStopped::class.java) {
            Sources.authed<Unit>(author, { fail("Signed-out account refreshed") }, batch::checkActive) {
                requests++
                batch.abandon()
                throw HttpError(401, "", "Expired")
            }
        }
        assertEquals(1, requests)
    }

    @Test fun receiptsNeverCrossSessionsAccountsOrEditedAttachments() {
        val batch = PhotoUploads()
        var requests = 0
        fun send(a: Account, list: List<ImageAttachment> = photos) {
            batch.prepare(a, list) { JsonPrimitive(++requests) }
        }
        send(mira)
        send(mira)
        assertEquals(3, requests)
        send(mira, listOf(ImageAttachment(photos[0].bytes, "New caption")) + photos.drop(1))
        assertEquals(4, requests)
        send(mira.copy(handle = "@kai"))
        send(mira.copy(token = "next"))
        assertEquals(10, requests)
        batch.forget(mira)
        send(mira)
        assertEquals(13, requests)
    }
}

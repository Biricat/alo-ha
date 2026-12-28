package app.marumaru

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.boundPan
import app.marumaru.ui.screens.pinchOffset
import app.marumaru.ui.screens.hidesMedia
import app.marumaru.ui.screens.mediaRevealKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaInteractionTest {
    private val video = Media("video", "poster", 0.5f, video = true)
    private val post = Post("post", Network.Private, "A", "@a", null, Epoch, "", media = listOf(video))

    @Test fun coversApplyEvenWhenTheVideoHasNoFlag() {
        val covered = post.copy(covered = true, unchecked = true)
        assertTrue(covered.hidesMedia(video, false, emptySet()))
        assertTrue(covered.hidesMedia(video, true, setOf("media:other")))
        assertFalse(covered.hidesMedia(video, true, setOf(post.mediaRevealKey)))
        assertTrue(post.copy(nudity = true).hidesMedia(video, true, emptySet()))
        assertFalse(post.copy(nudity = true).hidesMedia(video, false, emptySet()))
        assertTrue(post.hidesMedia(video.copy(sensitive = true), true, emptySet()))
        assertFalse(post.hidesMedia(video, true, emptySet()))
    }

    @Test fun guardedPhotosAndVideoPostersHaveNoModelUntilReveal() {
        for (m in listOf(Media("full", "small", 1f), video)) {
            val p = post.copy(media = listOf(m))
            for (guarded in listOf(p.copy(covered = true), p.copy(unchecked = true), p.copy(picturesPending = true))) {
                val hidden = guarded.hidesMedia(m, false, emptySet())
                assertTrue(hidden)
                assertNull(m.feedImage(false, hidden))
                assertFalse(guarded.hidesMedia(m, false, setOf(p.mediaRevealKey)))
            }
            val nsfw = p.copy(nsfw = true)
            assertFalse(nsfw.hidesMedia(m, false, emptySet()))
            assertNull(m.feedImage(false, nsfw.hidesMedia(m, true, emptySet())))
            val flagged = m.copy(sensitive = true)
            assertNull(flagged.feedImage(false)) // no reveal information during prefetch
            assertNull(flagged.feedImage(false, p.hidesMedia(flagged, true, emptySet())))
            val revealed = p.hidesMedia(flagged, true, setOf(p.mediaRevealKey))
            assertEquals(m.thumb, flagged.feedImage(false, revealed))
            assertEquals(m.thumb, flagged.feedImage(true, revealed))
        }
    }

    @Test fun revealBelongsToTheAccountAndExactAttachments() {
        val p = post.copy(covered = true, via = "reader", media = listOf(video.copy(thumb = "signed-preview")))
        val key = p.mediaRevealKey
        assertFalse("signed-preview" in key)
        assertFalse(p.copy(liked = true).hidesMedia(p.media.first(), true, setOf(key)))
        assertTrue(p.copy(via = "other").hidesMedia(p.media.first(), true, setOf(key)))
        assertTrue(p.copy(media = listOf(video)).hidesMedia(video, true, setOf(key)))
    }

    @Test fun panStopsAtImageEdgesAndCentersLetterboxedAxes() {
        val phone = IntSize(400, 800)
        val drag = Offset(-900f, 900f)
        assertEquals(Offset.Zero, boundPan(drag, 1f, phone, 0.5f))
        assertEquals(Offset(-200f, 400f), boundPan(drag, 2f, phone, 0.5f))
        assertEquals(Offset(-200f, 0f), boundPan(drag, 2f, phone, 2f))
        assertEquals(Offset(0f, 400f), boundPan(drag, 2f, phone, 0.125f))
        val small = Offset(7f, -4f)
        assertEquals(small, boundPan(small, 3f, phone, 0.5f))
    }

    @Test fun pinchKeepsTheTouchedPixelUnderTheFingersUntilAnEdge() {
        val viewport = IntSize(400, 800)
        val touch = Offset(300f, 250f)
        val pan = Offset(10f, 15f)
        val next = pinchOffset(Offset.Zero, 2f, pan, touch, viewport)
        assertEquals(Offset(-90f, 165f), next)
        assertEquals(Offset.Zero, pinchOffset(next, .5f, -pan, touch + pan, viewport))
        assertEquals(pan, pinchOffset(Offset.Zero, 1f, pan, Offset.Unspecified, viewport))
    }
}

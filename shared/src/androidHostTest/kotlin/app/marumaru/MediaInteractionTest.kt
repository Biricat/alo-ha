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

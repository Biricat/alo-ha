package app.marumaru

import app.marumaru.ui.components.backProgress
import app.marumaru.ui.screens.dismissMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackGestureTest {
    @Test fun interruptedBackTracksImmediatelyInBothDirections() {
        for (origin in listOf(.3f, .7f, 1f)) {
            assertEquals(origin, backProgress(origin, 0f), .001f)
            assertEquals(0f, backProgress(origin, 1f), .001f)
            assertTrue(backProgress(origin, .8f) < backProgress(origin, .7f))
            val caught = backProgress(origin, .4f)
            assertEquals(caught, backProgress(caught, 0f), .001f)
        }
    }

    @Test fun fastReversalsRestoreTheGallery() {
        for (direction in listOf(-1f, 1f)) {
            assertFalse(dismissMedia(direction * 400f, 1000, -direction * 3200f, 2f))
            assertTrue(dismissMedia(direction * 400f, 1000, 0f, 2f))
            assertTrue(dismissMedia(direction * 65f, 1000, direction * 3200f, 2f))
            assertFalse(dismissMedia(direction * 8f, 1000, direction * 3200f, 2f))
        }
    }
}

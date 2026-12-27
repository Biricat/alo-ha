package app.marumaru

import app.marumaru.features.MediaFit
import app.marumaru.net.json
import org.junit.Assert.*
import org.junit.Test

class MediaFitTest {
    @Test fun onlyTheSelectedDestinationsConstrainThePhoto() {
        assertEquals(8_000_000, MediaFit.imageLimit(listOf(8_000_000)))
        assertEquals(3_000_000, MediaFit.imageLimit(listOf(8_000_000, 3_000_000)))
        assertEquals(950_000, MediaFit.imageLimit(listOf(8_000_000, MediaFit.DEFAULT_IMAGE_LIMIT)))
        assertEquals(950_000, MediaFit.imageLimit(emptyList()))
    }

    @Test fun videoChecksTotalAndDailyQuotaInBytes() {
        val me = json.parseToJsonElement("""{"videoQuota":8000000000,"videoQuotaDaily":50000000}""")
        val used = json.parseToJsonElement("""{"videoQuotaUsed":7910000000,"videoQuotaUsedDaily":10000000}""")
        val room = MediaFit.videoRoom(me, used)
        assertEquals(40_000_000L, room)
        assertFalse(MediaFit.tooLarge(39_999_999, room))
        assertFalse(MediaFit.tooLarge(40_000_000, room))
        assertTrue(MediaFit.tooLarge(40_000_001, room))
        assertNull(MediaFit.videoRoom(json.parseToJsonElement("""{"videoQuota":-1}"""), null))
    }

    @Test fun onlyOversizeCopiesShrinkAndTheLoopHasALowerBound() {
        assertNull(MediaFit.smallerSide(2048, 949999, 950000))
        assertNull(MediaFit.smallerSide(2048, 950000, 950000))
        assertTrue(MediaFit.smallerSide(2048, 950001, 950000)!! in 320..2047)
        assertNull(MediaFit.smallerSide(320, 950001, 950000))
        assertNull(MediaFit.smallerSide(2048, 1, 0))
    }
}

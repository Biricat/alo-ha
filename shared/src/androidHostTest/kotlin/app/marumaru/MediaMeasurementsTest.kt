package app.marumaru

import app.marumaru.ui.screens.MediaMeasurements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaMeasurementsTest {
    @Test fun aLongFeedKeepsOnlyRecentMeasurements() {
        val cache = MediaMeasurements(32)
        repeat(3) { run ->
            repeat(1_000) { index -> cache["$run/$index"] = 1.5f }
            assertEquals(1.5f, cache["$run/968"])
            assertEquals(1.5f, cache["$run/999"])
            assertNull(cache["$run/967"])
            if (run > 0) assertNull(cache["${run - 1}/999"])
        }
    }

    @Test fun revisitingAnImageKeepsItsMeasurement() {
        val cache = MediaMeasurements(2)
        cache["visible"] = 0.75f
        cache["previous"] = 2f
        assertEquals(0.75f, cache["visible"])
        cache["next"] = 1f
        assertEquals(0.75f, cache["visible"])
        assertNull(cache["previous"])
    }

    @Test fun badDimensionsCannotChangeTheLayout() {
        val cache = MediaMeasurements(4)
        cache["picture"] = 1.5f
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            cache["picture"] = bad
            assertEquals(1.5f, cache["picture"])
        }
    }
}

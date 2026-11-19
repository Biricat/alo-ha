package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.net.time
import kotlin.test.assertEquals
import kotlin.test.Test

class TimeTest {
    @Test fun serverTimesInEveryShapeTheySend() {
        assertEquals(1_762_682_400_000, time("2025-11-09T10:00:00Z").toEpochMilliseconds())
        assertEquals(1_762_682_400_000, time("2025-11-09T19:00:00+09:00").toEpochMilliseconds())
        assertEquals(1_762_682_400_000, time("2025-11-09T10:00:00").toEpochMilliseconds()) // no offset: UTC
        assertEquals(1_762_682_400_123, time("2025-11-09T10:00:00.123Z").toEpochMilliseconds())
        assertEquals(Epoch, time("not a time"))
        assertEquals(Epoch, time(null))
    }
}

package app.marumaru

import app.marumaru.i18n.uiText
import app.marumaru.model.TimeStyle
import app.marumaru.platform.localizedInteger
import app.marumaru.ui.screens.timeLabel
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeLabelTest {
    @Test fun relativeTimesChangeUnitsAtTheBoundary() {
        val now = Instant.parse("2026-01-03T12:00:00Z")
        fun label(secondsAgo: Int) = timeLabel(now - secondsAgo.seconds, TimeStyle.Relative, now)
        assertEquals(uiText.now, label(-1))
        assertEquals(uiText.now, label(59))
        assertEquals(uiText.minutesShort(localizedInteger(1)), label(60))
        assertEquals(uiText.minutesShort(localizedInteger(59)), label(3599))
        assertEquals(uiText.hoursShort(localizedInteger(1)), label(3600))
        assertEquals(uiText.daysShort(localizedInteger(2)), label(172800))
    }
}

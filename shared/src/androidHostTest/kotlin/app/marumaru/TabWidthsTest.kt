package app.marumaru

import org.junit.Assert.*
import org.junit.Test

class TabWidthsTest {
    @Test fun tabsStayEvenWhenTheirLabelsFit() {
        assertEquals(List(5) { 1f }, tabWidths(360, 58, listOf(44, 64, 34, 44, 64)))
        assertEquals(List(4) { 1f }, tabWidths(320, 44, listOf(72, 48, 50, 76)))
    }

    @Test fun shareRoomWithoutCrowdingTapTargetsOrSplittingLabels() {
        val widths = listOf(61, 81, 47, 54, 84)
        val slots = requireNotNull(tabWidths(360, 58, widths))
        assertEquals(360f, slots.sum(), .01f)
        widths.forEachIndexed { index, width -> assertTrue(slots[index] >= maxOf(width, 58)) }
        assertNull(tabWidths(320, 58, widths))
        assertNull(tabWidths(360, 44, listOf(212, 104, 61, 135)))
    }
}

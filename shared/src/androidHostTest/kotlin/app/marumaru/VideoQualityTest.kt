package app.marumaru

import app.marumaru.ui.screens.videoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {
    @Test fun sizeAndOrientationLimitTheStream() {
        assertEquals(360, videoQuality(640, 960, 16f / 9, false, false).shortSide)
        assertEquals(720, videoQuality(720, 1280, 9f / 16, false, false).shortSide)
        assertEquals(720, videoQuality(0, 0, null, false, false).shortSide)
        assertEquals(2160, videoQuality(3840, 2160, null, false, false).shortSide)
    }

    @Test fun changingConnectionAdjustsCapsWithoutChangingTheSource() {
        val wifi = videoQuality(1920, 1080, null, false, true)
        val mobile = videoQuality(1920, 1080, null, true, false)
        val saver = videoQuality(1920, 1080, null, true, true)
        assertEquals(1080, wifi.shortSide)
        assertEquals(720, mobile.shortSide)
        assertEquals(480, saver.shortSide)
        assertTrue(wifi.peakBitrate > mobile.peakBitrate && mobile.peakBitrate > saver.peakBitrate)
    }
}

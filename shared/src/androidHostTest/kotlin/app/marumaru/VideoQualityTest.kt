package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.videoProgressKey
import app.marumaru.ui.screens.videoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {
    @Test fun privatePlaybackHistoryDoesNotStoreSignedUrlsOrSharePositions() {
        val video = Media("https://friends.example/v?signature=temporary", null, null, video = true)
        val renewed = video.copy(url = "https://friends.example/v?signature=fresh")
        val post = Post("pn:friends.example:1", Network.Private, "A", "@a", null, Epoch, "", media = listOf(video), via = "first")
        val key = post.videoProgressKey(video)
        assertTrue(key.matches(Regex("private:[0-9a-f]{64}")))
        assertEquals(key, post.copy(media = listOf(renewed)).videoProgressKey(renewed))
        assertTrue(key != post.copy(via = "second").videoProgressKey(video))
        assertEquals(video.url, post.copy(network = Network.PeerTube).videoProgressKey(video))
    }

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

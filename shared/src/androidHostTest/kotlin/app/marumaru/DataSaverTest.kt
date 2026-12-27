package app.marumaru

import app.marumaru.model.Media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DataSaverTest {
    private val photo = Media("photo.jpg", "small.jpg", 1f)
    private val clip = Media("video.mp4", "frame.jpg", 1f, video = true)

    @Test fun posterRequestsNeverFallBackToTheMovie() {
        for (saving in listOf(true, false)) {
            assertEquals("frame.jpg", clip.feedImage(saving))
            for (thumb in listOf(null, "", clip.url, "video.mp4?token=example", "stream.M3U8")) {
                assertNull(clip.copy(thumb = thumb).feedImage(saving))
            }
        }
    }

    @Test fun meteredFeedDefersOriginalsAndHiddenMediaUntilTapped() {
        val animation = photo.copy(url = "animated.GIF?version=2")
        val original = photo.copy(thumb = null)
        val feed = listOf(photo, clip, animation, original)
        assertEquals(listOf("small.jpg", "frame.jpg", "small.jpg"), feed.mapNotNull { it.feedImage(true) })
        assertEquals(listOf("small.jpg", "frame.jpg", animation.url, original.url), feed.mapNotNull { it.feedImage(false) })
        for (item in feed) {
            assertNull(item.feedImage(true, hidden = true))
            assertNull(item.feedImage(false, hidden = true))
        }
        assertNull(photo.copy(thumb = photo.url).feedImage(true))
        assertEquals("photo.jpg", original.url)
    }
}

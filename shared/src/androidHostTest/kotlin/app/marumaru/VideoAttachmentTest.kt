package app.marumaru

import app.marumaru.ui.platform.bufferedVideoSize
import app.marumaru.ui.platform.videoContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoAttachmentTest {
    @Test fun bufferedUploadChecksLengthBeforeNarrowing() {
        assertNull(bufferedVideoSize(null))
        assertNull(bufferedVideoSize(-1L))
        assertNull(bufferedVideoSize(0L))
        assertEquals(1, bufferedVideoSize(1L))
        assertEquals(Int.MAX_VALUE, bufferedVideoSize(Int.MAX_VALUE.toLong()))
        assertNull(bufferedVideoSize(Int.MAX_VALUE + 1L))
        assertNull(bufferedVideoSize(Long.MAX_VALUE))
    }

    @Test fun movieTypeFollowsThePreservedExtension() {
        fun type(name: String) = videoContentType(name) {
            when (it) {
                "m4v" -> "video/x-m4v"
                "webm" -> "video/webm"
                "jpg" -> "image/jpeg"
                else -> null
            }
        }
        assertEquals("video/quicktime", type("clip.MOV"))
        assertEquals("video/quicktime", type("clip.qt"))
        assertEquals("video/mp4", type("clip.Mp4"))
        assertEquals("video/x-m4v", type("clip.M4V"))
        assertEquals("video/webm", type("clip.webm"))
        for (name in listOf("clip", "clip.", "clip.unknown", "clip.mov.jpg")) {
            assertEquals("application/octet-stream", type(name))
        }
    }
}

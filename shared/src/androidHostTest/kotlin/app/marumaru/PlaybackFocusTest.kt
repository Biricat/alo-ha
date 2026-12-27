package app.marumaru

import app.marumaru.ui.screens.PlaybackFocus
import org.junit.Assert.*
import org.junit.Test

class PlaybackFocusTest {
    @Test fun handOffBeforeReadingPositionAndIgnoreLateDisposal() {
        val focus = PlaybackFocus()
        val events = mutableListOf<String>()
        var position = 0
        val inline = focus.Session({ events += "inline $position" }, { events += "quiet"; position = 17; true })
        val full = focus.Session({ events += "full $position" }, { events += "quiet"; position = 23; true })
        inline.enter()
        inline.enter()
        full.enter()
        inline.leave()
        assertTrue(full.active)
        assertFalse(inline.active)
        inline.enter()
        full.leave()
        assertEquals(listOf("inline 0", "quiet", "full 17", "quiet", "inline 23"), events)
    }

    @Test fun resumeOnlyIfPlayingBeforeTheInterruption() {
        for (playing in listOf(true, false)) {
            val focus = PlaybackFocus()
            val starts = mutableListOf<Boolean>()
            val video = focus.Session({ starts += it }, { playing })
            video.enter()
            video.leave()
            assertFalse(video.active)
            video.leave()
            video.enter()
            assertEquals(listOf(true, playing), starts)
        }
    }
}

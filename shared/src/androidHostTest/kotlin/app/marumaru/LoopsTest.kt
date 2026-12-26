package app.marumaru

import app.marumaru.net.json
import app.marumaru.net.post
import app.marumaru.networks.loops.Loops
import app.marumaru.ui.screens.comments
import app.marumaru.ui.screens.shortVideo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopsTest {
    // Trimmed from loops.video's /api/web/feed.
    private val video = Json.parseToJsonElement("""
        {"id":"247567564705711794","account":{"id":"239929928252636364","name":"mosss","display_name":"mosss","username":"mosss","avatar":"https://x/a.jpg"},
         "caption":"Vintage ASCII #art","url":"https://loops.video/v/dLymdMckqO","is_sensitive":false,
         "media":{"thumbnail":"https://x/t.jpg","src_url":"https://x/v.720p.mp4","hls_url":null,"duration":25,"width":720,"height":1000},
         "likes":171,"shares":2,"comments":4,"has_liked":true,"lang":"en","created_at":"2026-02-09T15:07:00+00:00"}
    """)

    @Test fun mapsAVerticalVideo() {
        val p = Loops.post(video, "loops.video", null)
        assertEquals("@mosss@loops.video", p.handle)
        assertEquals("247567564705711794", p.nativeId)
        assertEquals("239929928252636364", p.authorId)
        assertEquals("https://x/v.720p.mp4", p.media.single().url)
        assertTrue(p.shortVideo() != null) // 720×1000 is taller than wide: it plays in Shorts
        assertEquals(171, p.appreciations)
        assertTrue(p.liked)
    }

    @Test fun remoteAccountsKeepTheirServer() {
        val remote = Json.parseToJsonElement("""{"id":"1","username":"bob@other.social","display_name":"Bob"}""")
        assertEquals("@bob@other.social", Loops.person(remote, "loops.video", null).handle)
    }
}

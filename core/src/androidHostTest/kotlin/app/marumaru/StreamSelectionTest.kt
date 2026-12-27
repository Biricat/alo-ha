package app.marumaru

import app.marumaru.features.Feeds
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamSelectionTest {
    private val files = """
        [
          {"resolution":{"id":1080},"fileUrl":"high"},
          {"resolution":{"id":360},"fileUrl":"low"},
          {"resolution":{"id":480},"fileUrl":" "},
          {"resolution":{"id":720},"fileUrl":"medium"}
        ]
    """
    private fun choose(json: String, side: Int = 480) = Feeds.peerTubeStream(Json.parseToJsonElement(json), side)

    @Test fun usesAdaptivePlaylistWhenAvailable() {
        val sources = """{"streamingPlaylists":[{},{"playlistUrl":"adaptive"}],"files":$files}"""
        assertEquals("adaptive", choose(sources))
    }

    @Test fun picksClosestUsableProgressiveFileBelowTheLimit() {
        val sources = """{"files":$files}"""
        assertEquals("low", choose(sources, 240))
        assertEquals("low", choose(sources, 480))
        assertEquals("medium", choose(sources, 720))
        assertEquals("high", choose(sources, 2160))
        assertEquals("medium", choose("""{"streamingPlaylists":[{"files":$files}]}""", 800))
    }

    @Test fun keepsSingleAndUnknownResolutionFilesPlayable() {
        assertEquals("only", choose("""{"files":[{"fileUrl":"only"}]}"""))
        assertEquals("only", choose("""{"files":[{"fileUrl":"only","resolution":{"id":1080}}]}"""))
        assertNull(choose("""{"files":[{"fileUrl":""}]}"""))
        assertNull(choose("{}"))
    }
}

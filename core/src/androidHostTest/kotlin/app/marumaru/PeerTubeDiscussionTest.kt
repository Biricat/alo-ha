package app.marumaru

import app.marumaru.features.Social
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.HttpError
import app.marumaru.net.json
import app.marumaru.networks.peertube.peertubeReplies
import org.junit.Assert.*
import org.junit.Test

class PeerTubeDiscussionTest {
    private val video = Post("tube:42", Network.PeerTube, "Lani", "@lani", null, Epoch, "Sunrise",
        nativeId = "42", host = "video.example", via = "reader")
    private val base = "https://video.example/api/v1/videos/42/comment-threads"
    private val first = """{"id":17,"videoId":42,"threadId":17,"totalReplies":2}"""

    @Test fun openACommentFromVideoAndRetryWithoutChangingTheVideoId() {
        val comment = peertubeReplies(video, null) { url ->
            assertTrue(url.startsWith("$base?"))
            json.parseToJsonElement("""{"total":1,"data":[$first]}""")
        }.first.single().first
        val paths = mutableListOf<String>()
        val failed = runCatching {
            peertubeReplies(comment, null) { url ->
                paths += url
                throw HttpError(403, "", "Forbidden")
            }
        }
        assertTrue(failed.exceptionOrNull() is HttpError)
        val (children, cursor) = peertubeReplies(comment, null) { url ->
            paths += url
            json.parseToJsonElement("""{"comment":$first,"children":[
                {"comment":{"id":18,"videoId":42,"threadId":17},"children":[
                    {"comment":{"id":19,"videoId":42,"threadId":17},"children":[]}
                ]},
                {"comment":{"id":20,"isDeleted":true},"children":[]}
            ]}""")
        }
        assertEquals(listOf("$base/17", "$base/17"), paths)
        assertEquals(listOf("18" to 1, "19" to 2), children.map { it.first.nativeId to it.second })
        assertTrue(children.all { it.first.via == video.via && it.first.threadId == "42" })
        assertNull(cursor)
    }

    @Test fun openingAChildShowsOnlyItsDescendants() {
        val focus = video.copy(id = "tube-c:18", nativeId = "18", threadId = "42", replyRoot = "17" to "")
        val (children, next) = peertubeReplies(focus, null) { url ->
            assertEquals("$base/17", url)
            json.parseToJsonElement("""{"comment":$first,"children":[
                {"comment":{"id":18},"totalChildren":2,"children":[{"comment":{"id":19}}]},
                {"comment":{"id":20}}
            ]}""")
        }
        assertEquals("19", children.single().first.nativeId)
        assertEquals("1", next)
        val (more, end) = peertubeReplies(focus, next) { url ->
            assertEquals("https://video.example/api/v1/videos/42/comments/18/replies?start=1&count=30", url)
            json.parseToJsonElement("""{"total":2,"data":[{"comment":{"id":21}}]}""")
        }
        assertEquals("21", more.single().first.nativeId)
        assertNull(end)
    }

    @Test fun aCommentWithoutItsVideoCannotBeReadOrRatedAsAVideo() {
        val orphan = video.copy(id = "tube-c:17", nativeId = "17", threadId = null)
        var requests = 0
        assertTrue(runCatching { peertubeReplies(orphan, null) { requests++; error("wrong video") } }.isFailure)
        assertEquals(0, requests)
        assertFalse(Social.canRate(orphan))
        assertTrue(Social.canRate(video))
    }
}

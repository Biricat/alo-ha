package app.marumaru

import app.marumaru.features.Draft
import app.marumaru.features.DraftPoll
import app.marumaru.features.ImageAttachment
import app.marumaru.features.PostOptions
import app.marumaru.features.Social
import app.marumaru.features.VideoAttachment
import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.RequestBody
import org.junit.Assert.*
import org.junit.Test

class PostOptionsTest {
    private val mastodon = Account(Network.Mastodon, "test.invalid", "@mira", "")
    private val loops = mastodon.copy(network = Network.Loops)
    private val photo = ImageAttachment(byteArrayOf(1), "Sunrise")
    private val movie = VideoAttachment(RequestBody.EMPTY, "sunrise.mp4")
    private val parent = Post("17", mastodon.network, "Lani", "@lani", null, Epoch, "Hello",
        host = mastodon.host, via = mastodon.key, visibility = "private")

    @Test fun missingPrivateSettingsNeverImplyThatEveryoneCanReadADraft() {
        for (metadata in listOf(null, "{")) {
            val a = mastodon.copy(network = Network.Private, host = "missing-settings.invalid", extra = metadata)
            assertTrue(PostOptions.audiences(a).isEmpty())
            assertNotNull(Social.blocker(a, Draft("Hello")))
            assertNotNull(Social.blocker(a, Draft("Hello", audiences = mapOf(a.key to "circle"))))
        }
        val valid = mastodon.copy(network = Network.Private, host = "single-audience.invalid", extra = """{"name":"Cove"}""")
        assertNull(Social.blocker(valid, Draft("Hello")))
    }

    @Test fun switchingDestinationsKeepsTheDraftAndRejectsUnsupportedMedia() {
        val draft = Draft("Morning", images = listOf(photo), audiences = mapOf(mastodon.key to "private"))
        assertNull(Social.blocker(mastodon, draft))
        assertNotNull(Social.blocker(loops, draft))
        assertNotNull(Social.blocker(loops, draft.copy(replyTo = parent.copy(network = Network.Loops, visibility = null))))
        assertNull(Social.blocker(mastodon, draft))
        assertEquals("Morning", draft.text)
        assertSame(photo, draft.images.single())
        assertEquals("private", PostOptions.visibility(mastodon, draft))
        assertNotNull(Social.blocker(mastodon, draft.copy(poll = DraftPoll(listOf("Yes", "No")))))
        assertNotNull(Social.blocker(mastodon, draft.copy(images = List(5) { photo })))
    }

    @Test fun videoDestinationsRequireAVideoAndOnlyPeerTubeNeedsATitle() {
        val tube = loops.copy(network = Network.PeerTube)
        val draft = Draft("Morning", video = movie)
        assertTrue(PostOptions.video(loops))
        assertTrue(PostOptions.video(tube))
        assertNull(Social.blocker(loops, draft))
        assertNotNull(Social.blocker(tube, draft))
        assertNull(Social.blocker(tube, draft.copy(title = "Sunrise")))
        assertNotNull(Social.blocker(mastodon, draft))
        assertEquals(0, PostOptions.photos(tube, replying = true))
        assertEquals(0, PostOptions.photos(loops, replying = true))
        assertEquals(1, PostOptions.photos(loops.copy(network = Network.Hubzilla), replying = false))
    }

    @Test fun restrictedRepliesCannotBecomePublicWhenChangingAccounts() {
        val draft = Draft("Hi", replyTo = parent, audiences = mapOf(mastodon.key to "public"))
        assertEquals("private", PostOptions.visibility(mastodon, draft))
        assertNull(Social.blocker(mastodon, draft))
        assertNotNull(Social.blocker(mastodon.copy(handle = "@kai"), draft))
        assertNotNull(Social.blocker(mastodon, draft.copy(replyTo = parent.copy(visibility = "direct"))))
        assertFalse(Social.canQuote(mastodon, parent))
        assertNull(PostOptions.visibility(mastodon, Draft("Hi")))
        assertNotNull(Social.blocker(mastodon, Draft("Hi", audiences = mapOf(mastodon.key to "gone"))))
    }
}

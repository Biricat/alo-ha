package app.marumaru

import app.marumaru.features.InboxCheck
import app.marumaru.features.PrivatePush
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.NoticeKind
import app.marumaru.networks.private.NetManifest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class PrivatePushTest {
    @Test fun registrationIsSameOriginAndRequiresBothCapabilities() {
        val host = "friends.example"
        val m = NetManifest(name = "Friends", api = "/v1", features = listOf("push", "notifications"))
        assertEquals("https://friends.example/v1/me/push", PrivatePush.endpoint(host, m))
        assertNull(PrivatePush.endpoint(host, m.copy(features = listOf("notifications"))))
        assertNull(PrivatePush.endpoint(host, m.copy(features = listOf("push"))))
        listOf("http://friends.example/v1", "https://friends.example.other.net/v1", "https://friends.example@other.net/v1").forEach {
            assertNull(PrivatePush.endpoint(host, m.copy(api = it)))
        }
    }

    @Test fun previewsUseTheSenderAndCurrentMessageWithoutRepeatingTheSummary() {
        val time = Instant.fromEpochMilliseconds(1000)
        val who = Person(Network.Private, "1", "Maya", "@maya", null, "friends.example")
        val post = Post("2", Network.Private, who.name, who.handle, null, time, "See you tomorrow 👋")
        val n = Notice("3", Network.Private, NoticeKind.Reply, who, "maya commented: old text", time, post)
        assertEquals(InboxCheck.Preview("Maya replied", post.text), InboxCheck.privatePreview(n))
        assertEquals(InboxCheck.Preview("Maya mentioned you", post.text), InboxCheck.privatePreview(n.copy(kind = NoticeKind.Mention)))
        assertEquals(InboxCheck.Preview("Maya", "Liked your post"), InboxCheck.privatePreview(n.copy(kind = NoticeKind.Reaction)))
        assertEquals(InboxCheck.Preview("@maya", "Followed you"), InboxCheck.privatePreview(n.copy(kind = NoticeKind.Follow, who = who.copy(name = ""))))
        for (hidden in listOf(null, post.copy(cw = "Sensitive"), post.copy(nsfw = true))) {
            assertEquals("Open your inbox to view the reply", InboxCheck.privatePreview(n.copy(post = hidden)).text)
        }
    }

    @Test fun aWakeAndPollShareTheSameCursorEvenWithinOneSecond() {
        fun notice(id: String, ms: Long) = Notice(id, Network.Private, NoticeKind.Reply, null, "", Instant.fromEpochMilliseconds(ms))
        val old = notice("old", 500)
        val a = notice("a", 1000)
        val b = notice("b", 1000)
        val page = listOf(b, a, old)
        assertEquals(page, InboxCheck.fresh(page + page, 0, emptySet()))
        assertEquals(emptyList(), InboxCheck.fresh(page, -1, null))
        assertEquals(page, InboxCheck.fresh(page, 0, emptySet()))
        assertEquals(listOf(b), InboxCheck.fresh(page, 1000, setOf("a")))
        assertEquals(emptyList(), InboxCheck.fresh(page, 1000, setOf("a", "b")))
        assertEquals(emptyList(), InboxCheck.fresh(page, 1000, null))
    }
}

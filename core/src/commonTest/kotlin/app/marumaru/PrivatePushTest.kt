package app.marumaru

import app.marumaru.features.InboxCheck
import app.marumaru.features.PrivatePush
import app.marumaru.model.Network
import app.marumaru.model.Notice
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

    @Test fun aWakeAndPollShareTheSameCursorEvenWithinOneSecond() {
        fun notice(id: String, ms: Long) = Notice(id, Network.Private, NoticeKind.Reply, null, "", Instant.fromEpochMilliseconds(ms))
        val old = notice("old", 500)
        val a = notice("a", 1000)
        val b = notice("b", 1000)
        val page = listOf(b, a, old)
        assertEquals(emptyList(), InboxCheck.fresh(page, -1, null))
        assertEquals(page, InboxCheck.fresh(page, 0, emptySet()))
        assertEquals(listOf(b), InboxCheck.fresh(page, 1000, setOf("a")))
        assertEquals(emptyList(), InboxCheck.fresh(page, 1000, setOf("a", "b")))
        assertEquals(emptyList(), InboxCheck.fresh(page, 1000, null))
    }
}

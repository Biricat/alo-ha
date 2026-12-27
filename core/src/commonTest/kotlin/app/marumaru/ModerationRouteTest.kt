package app.marumaru

import app.marumaru.features.ModerationAction.*
import app.marumaru.features.moderationAccounts
import app.marumaru.features.target
import app.marumaru.model.*
import kotlin.test.*

class ModerationRouteTest {
    private val a = Account(Network.Mastodon, "example.org", "@a", "")
    private val b = a.copy(handle = "@b")
    private val tube = a.copy(network = Network.PeerTube, host = "videos.example")
    private val post = Post("id", a.network, "Lan", "@lan", null, Epoch, "Morning", host = a.host, via = b.key)
    private val users = listOf(a, b, tube)

    @Test fun originFirstAndNeverSubstituteAfterSignOut() {
        for (action in app.marumaru.features.ModerationAction.entries) {
            val choices = moderationAccounts(users, post.target(), action)
            assertEquals(listOf(b, a), choices)
            val next = moderationAccounts(users - b, post.target(), action)
            assertNull(next.firstOrNull { it.key == choices.first().key })
        }
    }

    @Test fun unsupportedMuteDoesNotBecomeABlock() {
        val target = post.copy(network = tube.network, host = tube.host).target()
        assertTrue(moderationAccounts(listOf(tube), target, Mute).isEmpty())
        assertEquals(listOf(tube), moderationAccounts(listOf(tube), target, Block))
        assertEquals(listOf(tube), moderationAccounts(users, target, Report))
        assertTrue(moderationAccounts(users, post.copy(network = Network.Private).target(), Report).isEmpty())
    }

    @Test fun contentRulesMatchAcrossFeedThreadAndAlerts() {
        val notice = Notice("n", post.network, NoticeKind.Reply, null, "", Epoch, post)
        val rules = FilterSpec(muted = listOf("spoiler"), hiddenTopics = setOf("sports"))
        for (p in listOf(post.copy(text = "Spoiler!"), post.copy(topics = setOf("sports")), post.copy(quoted = post.copy(text = "spoiler")))) {
            assertFalse(p.passesContent(rules))
            assertTrue(listOf(p).filtered(rules).isEmpty())
            assertTrue(rules.hidesNotice(notice.copy(post = p)))
            assertTrue(p.passesContent(FilterSpec()))
        }
        assertFalse(rules.hidesNotice(notice))
        assertTrue(rules.hidesNotice(notice.copy(text = "Spoiler", post = null)))
        assertTrue(rules.hidesNotice(notice.copy(post = post.copy(handle = "", text = "Spoiler"))))
        assertFalse(rules.copy(mediaOnly = true).hidesNotice(notice))
    }
}

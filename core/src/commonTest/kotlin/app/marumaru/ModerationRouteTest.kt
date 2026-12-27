package app.marumaru

import app.marumaru.features.ModerationAction.*
import app.marumaru.features.moderationAccounts
import app.marumaru.features.Moderation
import app.marumaru.net.json
import app.marumaru.features.target
import app.marumaru.model.*
import kotlin.test.*

class ModerationRouteTest {
    private val a = Account(Network.Mastodon, "example.org", "@a", "")
    private val b = a.copy(handle = "@b")
    private val tube = a.copy(network = Network.PeerTube, host = "videos.example")
    private val post = Post("id", a.network, "Lan", "@lan", null, Epoch, "Morning", host = a.host, via = b.key)
    private val users = listOf(a, b, tube)

    @Test fun privateServerNamesNeverLeaveTheDeviceForServerBlocks() {
        val members = users + a.copy(network = Network.Private, host = "members.example")
        fun recipients(host: String) = app.marumaru.features.serverBlockAccounts(members, host, "cove.example")
        assertTrue(recipients("Members.example.").isEmpty())
        assertTrue(recipients("cove.example").isEmpty())
        assertTrue(a in recipients("elsewhere.example"))
        assertFalse(a in recipients(a.host))
    }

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

    @Test fun profileActionsPreferTheirOriginalAccountAndRejectSimilarSearchResults() {
        val person = Person(a.network, "42", "Lan", "@lan", null, a.host, via = b.key)
        assertEquals(b, moderationAccounts(users, person.target(), Mute).first())
        val wrong = json.parseToJsonElement("""{"id":"10","acct":"lan@other.example"}""")
        val right = json.parseToJsonElement("""{"id":"20","acct":"lan@example.org"}""")
        assertEquals("20", Moderation.resolvedId(a, person.target(), listOf(wrong, right)))
        assertFails { Moderation.resolvedId(a, person.target(), listOf(wrong)) }
    }

    @Test fun editsOnlyAffectTheSelectedAccountAcrossAllSurfaces() {
        val matching = listOf(post.copy(text = "Spoiler"), post.copy(topics = setOf("sports")),
            post.copy(quoted = post.copy(via = null, topics = setOf("sports"))))
        val local = ContentRules(muted = listOf("spoiler"), hiddenTopics = setOf("sports"))
        val initial = FilterSpec(muted = listOf("device rule")).withRules(a.key, ContentRules(muted = listOf("alpha")))
        val saved = initial.withRules(b.key, local)
        val restored = json.decodeFromString(FilterSpec.serializer(), json.encodeToString(FilterSpec.serializer(), saved))
        val edited = restored.withRules(b.key, local.copy(muted = emptyList()))
        val removed = edited.withRules(b.key, ContentRules())
        assertEquals(initial, removed)
        fun checkVisible(p: Post, f: FilterSpec, visible: Boolean) {
            val rows = listOf(p)
            assertEquals(visible, rows.filtered(f).isNotEmpty())
            assertEquals(visible, rows.filtered(f.copy(networks = Network.entries.toSet()), keepOrder = true).isNotEmpty())
            assertEquals(visible, p.passesContent(f))
            assertEquals(visible, pickComments(listOf(p to 1), f, emptyMap(), false, emptySet()).list.isNotEmpty())
            assertEquals(visible, !f.hidesNotice(Notice("n", p.network, NoticeKind.Reply, null, p.text, Epoch, p)))
        }
        for (p in matching) {
            checkVisible(p, restored, false)
            checkVisible(p.copy(via = a.key), restored, true)
            checkVisible(p, removed, true)
        }
        checkVisible(post, restored, true)
        checkVisible(matching[0], edited, true)
        checkVisible(matching[1], edited, false)
        checkVisible(post.copy(text = "device rule"), restored, false)
        checkVisible(post.copy(text = "alpha", via = a.key), removed, false)
        val summary = Notice("${b.key}:123", a.network, NoticeKind.Mention, null, "Spoiler", Epoch)
        assertTrue(restored.hidesNotice(summary))
        assertFalse(restored.hidesNotice(summary.copy(id = "${a.key}:123")))
    }
}

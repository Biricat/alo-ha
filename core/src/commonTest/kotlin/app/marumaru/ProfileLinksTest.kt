package app.marumaru

import app.marumaru.features.ProfileLinks
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.TextFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileLinksTest {
    private val sky = "https://bsky.app/profile/lan.example"
    private val masto = "https://social.example/@lani"
    private val a = Person(Network.Bluesky, "did:plc:lani", "Lan", "@lan.example", "same", "bsky.app", bio = masto, via = "one")
    private val b = Person(Network.Mastodon, "12", "Lan", "@lani", "same", "social.example", via = "two",
        bioFormat = TextFormat.Html, bioBody = """<p><a href="$sky/">web</a></p>""")

    @Test fun requireCurrentReciprocalPublicEvidence() {
        val first = ProfileLinks().observed(a).observed(b.copy(bioBody = ""))
        assertTrue(first.connections(a).isEmpty())
        val both = first.observed(b)
        assertEquals(b.id, both.connections(a).single().ref.id)
        assertEquals(a.id, both.connections(b).single().ref.id)
        assertNull(both.connections(a).single().ref.via)
        assertEquals("@lani@social.example", both.connections(a).single().address)
        assertTrue(both.observed(a.copy(bio = "")).connections(b).isEmpty())
        assertTrue(both.observed(b.copy(bioBody = "")).connections(a).isEmpty())
    }

    @Test fun rejectMentionsSpoofedLinksPrivateAndRelayedProfiles() {
        listOf(
            b.copy(bioBody = """<a href="https://elsewhere.example">$sky</a>"""),
            b.copy(bioBody = """<a class="mention" href="$sky">@lan</a>"""),
            b.copy(bioBody = """<a data-href="$sky">web</a>"""),
            b.copy(network = Network.Private),
            b.copy(handle = "@lani@elsewhere.example"),
        ).forEach { assertTrue(ProfileLinks().observed(a).observed(it).connections(a).isEmpty()) }
        assertTrue(ProfileLinks().observed(a.copy(bio = "$masto/posts/9")).observed(b).connections(b).isEmpty())
    }
}

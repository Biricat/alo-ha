package app.marumaru

import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.Epoch
import app.marumaru.ui.state.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PicturesTest {
    private fun post(handle: String, avatar: String?, host: String = "friends.example") = Post("p", Network.Private, "a", handle, avatar, Epoch, "hi", host = host)

    @Test fun oneAnswerWhoeverAsks() {
        val me = Account(Network.Private, "friends.example", "@Pat", "t")
        assertNull(Pictures.of(me))
        assertEquals("saved", Pictures.of(Network.Private, "@Pat", "friends.example", "saved")) // nothing heard yet
        Pictures.heard(listOf(post("@pat", "https://x/1.jpg")))
        assertEquals("https://x/1.jpg", Pictures.of(me))
        assertEquals("https://x/1.jpg", Pictures.of(Network.Private, "@Pat", "friends.example", "saved"))
        // Taken away on the server: gone here too, whatever an older copy says.
        Pictures.heard(listOf(post("@Pat", null)))
        assertNull(Pictures.of(me))
        assertNull(Pictures.of(Network.Private, "@Pat", "friends.example", "saved"))
    }

    @Test fun someoneElseWithTheNameStaysApart() {
        Pictures.heard(listOf(post("@kim", "a"), post("@kim", "b", host = "work.example")))
        assertEquals("a", Pictures.of(Network.Private, "@kim", "friends.example", null))
        assertEquals("b", Pictures.of(Network.Private, "@kim", "work.example", null))
    }

    @Test fun sparsePostsDoNotUndoAnExplicitProfileChange() {
        for (network in listOf(Network.Nostr, Network.Hubzilla)) {
            val person = Person(network, "1", "Sam", "sam", "a", "friends.example")
            Pictures.heard(person)
            Pictures.heard(listOf(post("sam", null).copy(network = network)))
            assertEquals("a", Pictures.of(network, "sam", person.host, null))
            Pictures.heard(person.copy(avatar = null))
            assertNull(Pictures.of(network, "sam", person.host, "saved"))
        }
    }

    @Test fun removalSurvivesAQuoteAndAnOfflineRestart() {
        val me = Account(Network.Private, "friends.example", "@lou", "t")
        val quote = post("@other", null).copy(quoted = post("@lou", "old"))
        Pictures.heard(listOf(quote, post("@lou", null)))
        Pictures.heard(listOf(quote))
        assertNull(Pictures.of(me))
        val saved = Pictures.saved(listOf(me))
        assertEquals("", saved[me.key])
        Pictures.heard(me.network, me.handle, me.host, saved.getValue(me.key))
        assertNull(Pictures.of(me.network, me.handle, me.host, "old"))
        assertEquals(emptyMap<String, String>(), Pictures.saved(emptyList()))
    }
}

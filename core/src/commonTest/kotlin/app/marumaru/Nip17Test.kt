package app.marumaru

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Nip17Test {
    private val alice = NostrSign.newSecret()
    private val bob = NostrSign.newSecret()
    private val bobPub = NostrSign.pubkey(bob)

    @Test fun roundTrip() {
        val wrap = Nip17.wrap(alice, listOf(bobPub), bobPub, "hi bob", now = 1_700_000_000)
        assertEquals("1059", wrap["kind"].str)
        assertNotEquals(NostrSign.pubkey(alice), wrap["pubkey"].str)
        assertTrue(NostrSign.verify(wrap))
        val r = Nip17.unwrap(bob, wrap)!!
        assertEquals("hi bob", r.text)
        assertEquals(NostrSign.pubkey(alice), r.author)
        assertEquals(listOf(bobPub), r.to)
        assertEquals(1_700_000_000, r.at)
        // The sender's own copy opens for the sender.
        assertEquals("hi bob", Nip17.unwrap(alice, Nip17.wrap(alice, listOf(bobPub), NostrSign.pubkey(alice), "hi bob"))!!.text)
    }

    @Test fun othersCantOpen() = assertNull(Nip17.unwrap(NostrSign.newSecret(), Nip17.wrap(alice, listOf(bobPub), bobPub, "x")))

    @Test fun tamperedEventFailsVerify() {
        val e = NostrSign.event(alice, 1, "a")
        assertTrue(NostrSign.verify(e))
        assertTrue(!NostrSign.verify(JsonObject(e + ("content" to JsonPrimitive("b")))))
    }
}

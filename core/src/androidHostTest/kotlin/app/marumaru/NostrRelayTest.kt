package app.marumaru

import app.marumaru.net.RELAY_FRAME_BYTES
import app.marumaru.net.RelayReply
import app.marumaru.net.isSecureRelay
import app.marumaru.net.str
import app.marumaru.networks.nostr.NostrSign
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NostrRelayTest {
    private val key = NostrSign.newSecret()
    private val at = 1_700_000_000L
    private val event = NostrSign.event(key, 3, "hello 🐙\n\"ok\"", listOf(listOf("p", "friend")), at)
    private val query = """{"authors":["${event["pubkey"].str}"],"kinds":[3],"limit":1}"""

    @Test fun onlyAcceptsAValidSignatureOverTheWholeEvent() {
        assertTrue(NostrSign.verified(event, at))
        for ((field, altered) in listOf(
            "id" to JsonPrimitive("0".repeat(64)),
            "sig" to JsonPrimitive("0".repeat(128)),
            "sig" to JsonPrimitive(""),
            "pubkey" to JsonPrimitive("g".repeat(64)),
            "content" to JsonPrimitive("other"),
            "created_at" to JsonPrimitive(at.toString()),
            "kind" to JsonPrimitive("3"),
            "tags" to JsonArray(listOf(JsonArray(listOf(JsonPrimitive(1))))),
        )) {
            val changed = JsonObject(event + (field to altered))
            assertFalse(field, NostrSign.verified(changed, at))
        }
        for (field in event.keys) assertFalse(field, NostrSign.verified(JsonObject(event - field), at))
        assertFalse(NostrSign.verified(event, at - 601))
    }

    @Test fun checksSubscriptionAuthorKindIdTimeAndTagBeforeReturningARecord() {
        val reply = RelayReply(query)
        reply.receive("""["EVENT","other",$event]""")
        reply.receive("""["EOSE","other"]""")
        reply.receive("""["EVENT","q",${NostrSign.event(NostrSign.newSecret(), 3, "", createdAt = at)}]""")
        reply.receive("""["EVENT","q",${NostrSign.event(key, 0, "", createdAt = at)}]""")
        assertFalse(reply.done.isCompleted)
        assertTrue(reply.events.isEmpty())
        reply.receive("""["EVENT","q",$event]""")
        assertEquals(listOf(event), reply.events.toList())
        assertTrue(reply.done.isCompleted)
        for (filter in listOf("""{"#p":["other"]}""", """{"ids":["other"]}""", """{"since":${at + 1}}""", """{"until":${at - 1}}""")) {
            val wrong = RelayReply(filter)
            wrong.receive("""["EVENT","q",$event]""")
            assertTrue(filter, wrong.events.isEmpty())
        }
        val matches = RelayReply("""{"#p":["friend"],"ids":["${event["id"].str}"],"since":$at,"until":$at}""")
        repeat(2) { matches.receive("""["EVENT","q",$event]""") }
        assertEquals(listOf(event), matches.events.toList())
    }

    @Test fun badDataAndClosedSubscriptionsAreNeverCleanEmpties() {
        val empty = RelayReply(query)
        empty.receive("""["EOSE","q"]""")
        assertTrue(empty.done.isCompleted && !empty.done.isCancelled)
        for (frame in listOf("""["EVENT","q",{}]""", """["CLOSED","q","blocked"]""", "{", "é".repeat(RELAY_FRAME_BYTES / 2 + 1))) {
            val reply = RelayReply(query)
            reply.receive(frame)
            reply.receive("""["EOSE","q"]""")
            assertTrue(reply.events.isEmpty())
            assertTrue(reply.done.isCancelled)
        }
    }

    @Test fun aggregateBudgetAndCountApplyEvenToRepeatedMessages() {
        val reply = RelayReply(query)
        repeat(20) { reply.receive("""["NOTICE","${"a".repeat(RELAY_FRAME_BYTES - 100)}"]""") }
        assertTrue(reply.done.isCancelled)
        val many = RelayReply(query)
        repeat(1001) { many.receive("[]") }
        assertTrue(many.done.isCancelled)
    }

    @Test fun onlySecureRelayAddresses() {
        assertTrue(isSecureRelay("wss://relay.example:8443/stream"))
        for (url in listOf("ws://relay.example", "http://relay.example", "wss://", "wss://user@relay.example", "wss://relay.example\n")) {
            assertFalse(url, isSecureRelay(url))
        }
    }
}

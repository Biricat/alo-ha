package app.marumaru

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * NIP-17 private messages: the message (an unsigned kind-14 "rumor") is sealed for the recipient (kind 13, NIP-44,
 * signed by the sender), then gift-wrapped (kind 1059) by a one-time key, so relays see neither who wrote it nor
 * when (wrap and seal times are randomized; the message's own time is inside).
 */
object Nip17 {
    /** A decrypted message: who wrote it, the other people in it, what it says and when. */
    data class Rumor(val id: String, val author: String, val to: List<String>, val text: String, val at: Long)

    private fun ck(secret: String, peer: String) = Nip44.conversationKey(NostrSign.bytes(secret), NostrSign.bytes(peer))

    /** Up to two days back, so the outer times say nothing about when the message was sent. */
    private fun randomPast(now: Long) = now - (secureRandom(4).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) } % (2 * 24 * 3600))

    /** The gift wrap of [text] from [secret] to [recipient] (who receives this copy), for a chat with [peers]. */
    fun wrap(secret: String, peers: List<String>, recipient: String, text: String, now: Long = nowMillis() / 1000): JsonObject {
        val rumor = JsonObject(NostrSign.event(secret, 14, text, peers.map { listOf("p", it) }, now) - "sig")
        val seal = NostrSign.event(secret, 13, Nip44.encrypt(rumor.toString(), ck(secret, recipient)), emptyList(), randomPast(now))
        val oneTime = NostrSign.newSecret()
        return NostrSign.event(oneTime, 1059, Nip44.encrypt(seal.toString(), ck(oneTime, recipient)), listOf(listOf("p", recipient)), randomPast(now))
    }

    /** Opens a gift wrap addressed to [secret]'s key; null when it isn't a valid NIP-17 message for us. */
    fun unwrap(secret: String, wrap: JsonElement): Rumor? = runCatching {
        val seal = json.parseToJsonElement(Nip44.decrypt(wrap["content"].str!!, ck(secret, wrap["pubkey"].str!!)))
        require(seal["kind"].str == "13" && NostrSign.verify(seal))
        val author = seal["pubkey"].str!!
        val rumor = json.parseToJsonElement(Nip44.decrypt(seal["content"].str!!, ck(secret, author)))
        // The seal's signer must be the message's author, or anyone could put words in someone else's mouth.
        require(rumor["kind"].str == "14" && rumor["pubkey"].str == author)
        Rumor(rumor["id"].str.orEmpty(), author, rumor["tags"].list.filter { it[0].str == "p" }.mapNotNull { it[1].str }, rumor["content"].str.orEmpty(), rumor["created_at"].str?.toLongOrNull() ?: 0)
    }.getOrNull()

    /** Someone's DM relays (kind 10050), where their private messages go; empty when they publish none. */
    suspend fun dmRelays(pubkey: String): List<String> =
        NostrSign.latest(pubkey, 10050)?.get("tags")?.list.orEmpty().filter { it[0].str == "relay" }.mapNotNull { it[1].str }.filter { it.startsWith("wss://") }

    /** Signs a relay's NIP-42 challenge with [secret]. */
    fun auth(secret: String): NostrAuth = { relay, challenge -> NostrSign.event(secret, 22242, "", listOf(listOf("relay", relay), listOf("challenge", challenge))) }
}

package app.marumaru.networks.nostr

import app.marumaru.platform.nowMillis
import app.marumaru.config.AppConfig
import app.marumaru.model.Account
import app.marumaru.net.bool
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.nostrQueryAll
import app.marumaru.net.nostrRelays
import app.marumaru.net.str
import app.marumaru.platform.base64Decode
import app.marumaru.platform.base64Encode
import fr.acinq.secp256k1.Secp256k1
import app.marumaru.platform.aesCbc
import app.marumaru.platform.secureRandom
import app.marumaru.platform.sha256
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import app.marumaru.net.relaySocket
import app.marumaru.net.relayFrameSize

/** Nostr keys, event signing (NIP-01), publishing, and NIP-04 direct messages. The private key never leaves the device. */
object NostrSign {

    fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    fun bytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    fun newSecret(): String {
        while (true) {
            val k = secureRandom(32)
            if (Secp256k1.secKeyVerify(k)) return hex(k)
        }
    }

    /** x-only public key (hex) for a private key. */
    fun pubkey(secret: String): String = hex(Secp256k1.pubkeyCreate(bytes(secret)).copyOfRange(1, 33))

    /** A signed event, ready to publish. */
    fun event(secret: String, kind: Int, content: String, tags: List<List<String>> = emptyList(), createdAt: Long = nowMillis() / 1000): JsonObject {
        val pub = pubkey(secret)
        val tagJson = buildJsonArray { tags.forEach { t -> add(buildJsonArray { t.forEach { add(JsonPrimitive(it)) } }) } }
        val id = eventId(pub, createdAt, kind, tagJson, content)
        val sig = Secp256k1.signSchnorr(id, bytes(secret), secureRandom(32))
        return buildJsonObject {
            put("id", hex(id)); put("pubkey", pub); put("created_at", createdAt); put("kind", kind)
            put("tags", tagJson); put("content", content); put("sig", hex(sig))
        }
    }

    // NIP-01 has one exact serialization for both signing and verification.
    private fun eventId(pub: String, createdAt: Long, kind: Int, tags: JsonArray, content: String): ByteArray {
        val serial = buildJsonArray {
            add(JsonPrimitive(0)); add(JsonPrimitive(pub)); add(JsonPrimitive(createdAt)); add(JsonPrimitive(kind)); add(tags); add(JsonPrimitive(content))
        }.toString()
        return sha256(serial.encodeToByteArray(throwOnInvalidSequence = true))
    }

    private fun JsonElement?.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.number() = (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()
    private fun JsonElement?.hex(size: Int) = text()?.takeIf { s -> s.length == size && s.all { it in '0'..'9' || it in 'a'..'f' } }

    /** Only trust a relay event if it has a canonical shape, a plausible date and a valid author signature. */
    internal fun verified(event: JsonObject, now: Long = nowMillis() / 1000): Boolean {
        val pub = event["pubkey"].hex(64) ?: return false
        val sig = event["sig"].hex(128) ?: return false
        val id = event["id"].hex(64) ?: return false
        val createdAt = event["created_at"].number()?.takeIf { it in 0..now + 600 } ?: return false
        val kind = event["kind"].number()?.takeIf { it in 0..65535 }?.toInt() ?: return false
        val content = event["content"].text() ?: return false
        val tags = event["tags"] as? JsonArray ?: return false
        if (tags.any { tag -> tag !is JsonArray || tag.isEmpty() || tag.any { it.text() == null } }) return false
        return try {
            val hash = eventId(pub, createdAt, kind, tags, content)
            hash.contentEquals(bytes(id)) && Secp256k1.verifySchnorr(bytes(sig), hash, bytes(pub))
        } catch (_: Exception) {
            // Invalid UTF-8 or a malformed public key.
            false
        }
    }

    /** Sends [event] to every relay; succeeds if at least one accepts it. */
    suspend fun publish(event: JsonObject, relays: List<String> = nostrRelays) {
        val results = coroutineScope { relays.map { r -> async { runCatching { publishOne(r, event) }.getOrElse { it.friendly } } }.map { it.await() } }
        if (results.none { it == null }) error("No Nostr relay accepted it. ${results.filterNotNull().firstOrNull().orEmpty()} Check your relays in Settings.")
    }

    /** null on success, else the relay's reason. */
    private suspend fun publishOne(relay: String, event: JsonObject): String? {
        val done = CompletableDeferred<String?>()
        val id = event["id"].str
        val ws = relaySocket(relay,
            onOpen = { webSocket -> webSocket.send(buildJsonArray { add(JsonPrimitive("EVENT")); add(event) }.toString()) },
            onMessage = { text ->
                val m = runCatching { relayFrameSize(text); json.parseToJsonElement(text) }.getOrElse {
                    done.complete("Invalid relay reply")
                    null
                }
                if (m[0].str == "OK" && m[1].str == id) done.complete(if (m[2].bool) null else (m[3].str ?: "rejected"))
            },
            onFailure = { t -> done.complete(t.message ?: "connection failed") },
        )
        return try {
            withTimeout(AppConfig.RELAY_PUBLISH_TIMEOUT_MS) { done.await() }
        } finally {
            ws.close()
        }
    }

    // ---------- NIP-04 ----------

    private fun shared(secret: String, peer: String): ByteArray {
        val point = Secp256k1.pubKeyTweakMul(Secp256k1.pubkeyParse(bytes("02$peer")), bytes(secret))
        return point.copyOfRange(1, 33)
    }

    fun encrypt(secret: String, peer: String, text: String): String {
        val iv = secureRandom(16)
        return base64Encode(aesCbc(true, shared(secret, peer), iv, text.encodeToByteArray())) + "?iv=" + base64Encode(iv)
    }

    fun decrypt(secret: String, peer: String, payload: String): String {
        val (ct, iv) = payload.split("?iv=").takeIf { it.size == 2 } ?: error("not a NIP-04 message")
        return aesCbc(false, shared(secret, peer), base64Decode(iv), base64Decode(ct)).decodeToString()
    }

    /** The newest replaceable event of [kind] by [pubkey] (contact list, mute list, ...). */
    suspend fun latest(pubkey: String, kind: Int): JsonElement? =
        // Every relay, newest wins: the first to answer may not have it, and a missing list would be replaced by an empty one.
        nostrQueryAll("""{"kinds":[$kind],"authors":["$pubkey"],"limit":1}""").maxByOrNull { it["created_at"].str?.toLongOrNull() ?: 0 }

    /** Republishes a replaceable list event with [change] applied to its tags. */
    suspend fun updateList(secret: String, kind: Int, change: (List<List<String>>) -> List<List<String>>) {
        val old = latest(pubkey(secret), kind)
        val tags = old["tags"].list.map { t -> t.list.mapNotNull { it.str } }
        publish(event(secret, kind, old["content"].str.orEmpty(), change(tags)))
    }
}

/** The account's key, or a clear reason it can't sign. */
fun Account.nostrSecret(): String = secret ?: error("This Nostr account is read-only. Add your private key in Accounts to post.")

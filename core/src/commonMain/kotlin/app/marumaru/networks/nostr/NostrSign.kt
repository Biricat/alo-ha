package app.marumaru

import io.ktor.websocket.readText

import fr.acinq.secp256k1.Secp256k1
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import io.ktor.client.plugins.websocket.webSocket
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
        val id = idOf(pub, createdAt, kind, tagJson, content)
        val sig = Secp256k1.signSchnorr(id, bytes(secret), secureRandom(32))
        return buildJsonObject {
            put("id", hex(id)); put("pubkey", pub); put("created_at", createdAt); put("kind", kind)
            put("tags", tagJson); put("content", content); put("sig", hex(sig))
        }
    }

    // NIP-01: the id is the sha256 of this exact array, serialised without spaces.
    private fun idOf(pub: String, createdAt: Long, kind: Int, tags: JsonElement, content: String) = sha256(buildJsonArray {
        add(JsonPrimitive(0)); add(JsonPrimitive(pub)); add(JsonPrimitive(createdAt)); add(JsonPrimitive(kind)); add(tags); add(JsonPrimitive(content))
    }.toString().encodeToByteArray())

    /** Whether [e]'s id matches its contents and its signature is its author's. */
    fun verify(e: JsonElement): Boolean = runCatching {
        val id = idOf(e["pubkey"].str!!, e["created_at"].str!!.toLong(), e["kind"].str!!.toInt(), e["tags"] ?: JsonArray(emptyList()), e["content"].str!!)
        hex(id) == e["id"].str && Secp256k1.verifySchnorr(bytes(e["sig"].str!!), id, bytes(e["pubkey"].str!!))
    }.getOrDefault(false)

    /** Sends [event] to every relay; succeeds if at least one accepts it. */
    suspend fun publish(event: JsonObject, relays: List<String> = nostrRelays) {
        val results = coroutineScope { relays.map { r -> async { runCatching { publishOne(r, event) }.getOrElse { it.friendly } } }.map { it.await() } }
        if (results.none { it == null }) error("No Nostr relay accepted it. ${results.filterNotNull().firstOrNull().orEmpty()} Check your relays in Settings.")
    }

    /** null on success, else the relay's reason. */
    private suspend fun publishOne(relay: String, event: JsonObject): String? = nostrPublishOne(relay, event)

    // ---------- NIP-04 ----------

    private fun shared(secret: String, peer: String): ByteArray {
        val point = Secp256k1.pubKeyTweakMul(Secp256k1.pubkeyParse(bytes("02$peer")), bytes(secret))
        return point.copyOfRange(1, 33)
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun encrypt(secret: String, peer: String, text: String): String {
        val iv = secureRandom(16)
        val b64 = kotlin.io.encoding.Base64.Default
        return b64.encode(aesCbc(true, shared(secret, peer), iv, text.encodeToByteArray())) + "?iv=" + b64.encode(iv)
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun decrypt(secret: String, peer: String, payload: String): String {
        val (ct, iv) = payload.split("?iv=").takeIf { it.size == 2 } ?: error("not a NIP-04 message")
        val b64 = kotlin.io.encoding.Base64.Default
        return aesCbc(false, shared(secret, peer), b64.decode(iv), b64.decode(ct)).decodeToString()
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

/** Sends [event] to [relay]; null when the relay accepted it, else its reason. */
suspend fun nostrPublishOne(relay: String, event: JsonObject): String? = runCatching {
    val id = event["id"].str
    withTimeoutOrNull(10_000) {
        var answer: String? = "no answer"
        httpClient.webSocket(relay) {
            send(io.ktor.websocket.Frame.Text(buildJsonArray { add(JsonPrimitive("EVENT")); add(event) }.toString()))
            for (frame in incoming) {
                val text = (frame as? io.ktor.websocket.Frame.Text)?.let { it.readText() } ?: continue
                val m = runCatching { json.parseToJsonElement(text) as JsonArray }.getOrNull() ?: continue
                if (m[0].str == "OK" && m[1].str == id) { answer = if (m[2].bool) null else (m[3].str ?: "rejected"); break }
            }
        }
        answer
    } ?: "timed out"
}.getOrElse { it.message ?: "connection failed" }

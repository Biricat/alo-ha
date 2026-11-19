package app.marumaru.networks.nostr

import app.marumaru.platform.nowMillis
import app.marumaru.config.AppConfig
import app.marumaru.model.Account
import app.marumaru.net.bool
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.http
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.nostrQueryAll
import app.marumaru.net.nostrRelays
import app.marumaru.net.post
import app.marumaru.net.send
import app.marumaru.net.str
import android.util.Base64
import fr.acinq.secp256k1.Secp256k1
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Nostr keys, event signing (NIP-01), publishing, and NIP-04 direct messages. The private key never leaves the device. */
object NostrSign {
    private val random = SecureRandom()

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun bytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    fun newSecret(): String {
        while (true) {
            val k = ByteArray(32).also(random::nextBytes)
            if (Secp256k1.secKeyVerify(k)) return hex(k)
        }
    }

    /** x-only public key (hex) for a private key. */
    fun pubkey(secret: String): String = hex(Secp256k1.pubkeyCreate(bytes(secret)).copyOfRange(1, 33))

    /** A signed event, ready to publish. */
    fun event(secret: String, kind: Int, content: String, tags: List<List<String>> = emptyList(), createdAt: Long = nowMillis() / 1000): JsonObject {
        val pub = pubkey(secret)
        val tagJson = buildJsonArray { tags.forEach { t -> add(buildJsonArray { t.forEach { add(JsonPrimitive(it)) } }) } }
        // NIP-01: the id is the sha256 of this exact array, serialised without spaces.
        val serial = buildJsonArray {
            add(JsonPrimitive(0)); add(JsonPrimitive(pub)); add(JsonPrimitive(createdAt)); add(JsonPrimitive(kind)); add(tagJson); add(JsonPrimitive(content))
        }.toString()
        val id = MessageDigest.getInstance("SHA-256").digest(serial.encodeToByteArray())
        val sig = Secp256k1.signSchnorr(id, bytes(secret), ByteArray(32).also(random::nextBytes))
        return buildJsonObject {
            put("id", hex(id)); put("pubkey", pub); put("created_at", createdAt); put("kind", kind)
            put("tags", tagJson); put("content", content); put("sig", hex(sig))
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
        val ws = http.newWebSocket(Request.Builder().url(relay).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildJsonArray { add(JsonPrimitive("EVENT")); add(event) }.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = runCatching { json.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
                if (m[0].str == "OK" && m[1].str == id) done.complete(if (m[2].bool) null else (m[3].str ?: "rejected"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                done.complete(t.message ?: "connection failed")
            }
        })
        return try {
            withTimeoutOrNull(AppConfig.RELAY_PUBLISH_TIMEOUT_MS) { done.await() } ?: "timed out"
        } finally {
            ws.close(1000, null)
        }
    }

    // ---------- NIP-04 ----------

    private fun shared(secret: String, peer: String): ByteArray {
        val point = Secp256k1.pubKeyTweakMul(Secp256k1.pubkeyParse(bytes("02$peer")), bytes(secret))
        return point.copyOfRange(1, 33)
    }

    fun encrypt(secret: String, peer: String, text: String): String {
        val iv = ByteArray(16).also(random::nextBytes)
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(shared(secret, peer), "AES"), IvParameterSpec(iv)) }
        return Base64.encodeToString(c.doFinal(text.encodeToByteArray()), Base64.NO_WRAP) + "?iv=" + Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    fun decrypt(secret: String, peer: String, payload: String): String {
        val (ct, iv) = payload.split("?iv=").takeIf { it.size == 2 } ?: error("not a NIP-04 message")
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(shared(secret, peer), "AES"), IvParameterSpec(Base64.decode(iv, Base64.DEFAULT)))
        }
        return String(c.doFinal(Base64.decode(ct, Base64.DEFAULT)))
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

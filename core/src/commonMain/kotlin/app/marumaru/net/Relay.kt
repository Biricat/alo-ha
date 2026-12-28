package app.marumaru.net

import app.marumaru.networks.nostr.NostrSign
import app.marumaru.platform.ConcurrentLinkedQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Validate saved and manually entered addresses, and check again at the socket boundary. */
fun isSecureRelay(url: String): Boolean {
    if (!url.startsWith("wss://") || url.any { it.isWhitespace() || it.isISOControl() || it == '\\' || it == '#' }) return false
    val authority = url.drop(6).substringBefore('/').substringBefore('?')
    return authority.isNotBlank() && !authority.startsWith(':') && '@' !in authority
}

internal const val RELAY_FRAME_BYTES = 256 * 1024
private const val MAX_REPLY_BYTES = 4 * 1024 * 1024
private const val MAX_EVENTS = 500

internal fun relayFrameSize(text: String): Int {
    if (text.length > RELAY_FRAME_BYTES) throw ResponseTooLarge()
    val bytes = text.encodeToByteArray().size
    if (bytes > RELAY_FRAME_BYTES) throw ResponseTooLarge()
    return bytes
}

/** An invalid response must never look like a missing profile or list just before a write. */
internal class InvalidRelayReply : Exception("Couldn't verify the relay response.")

private fun JsonObject.matches(filter: JsonObject): Boolean {
    if ("authors" in filter && this["pubkey"] !in filter["authors"].list) return false
    if ("ids" in filter && this["id"] !in filter["ids"].list) return false
    if ("kinds" in filter && this["kind"] !in filter["kinds"].list) return false
    val time = this["created_at"].str?.toLongOrNull() ?: return false
    if ("since" in filter && time < (filter["since"].str?.toLongOrNull() ?: return false)) return false
    if ("until" in filter && time > (filter["until"].str?.toLongOrNull() ?: return false)) return false
    for ((key, values) in filter) {
        if (!key.startsWith('#')) continue
        val name = key.drop(1)
        if (this["tags"].list.none { tag -> tag[0].str == name && tag[1] in values.list }) return false
    }
    return true
}

/** One subscription per connection. Only the socket thread calls [receive]. */
internal class RelayReply(filter: String) {
    val request = json.parseToJsonElement(filter) as JsonObject
    val events = ConcurrentLinkedQueue<JsonElement>()
    val done = CompletableDeferred<Unit>()
    private val limit = (request["limit"].int ?: MAX_EVENTS).coerceIn(1, MAX_EVENTS)
    private val seen = mutableSetOf<String>()
    private var bytes = 0
    private var frames = 0
    private var rejected = false

    fun receive(text: String) {
        if (done.isCompleted) return
        try {
            bytes += relayFrameSize(text)
            if (bytes > MAX_REPLY_BYTES || ++frames > MAX_EVENTS * 2) throw ResponseTooLarge()
            val message = json.parseToJsonElement(text)
            if (message !is JsonArray || message.getOrNull(1) != JsonPrimitive("q")) return
            when (message.getOrNull(0).str) {
                "EVENT" -> {
                    val event = message.getOrNull(2) as? JsonObject
                    if (event == null || !event.matches(request) || !NostrSign.verified(event)) {
                        rejected = true
                        return
                    }
                    if (seen.add(event["id"].str!!)) events += event
                    if (seen.size >= limit) done.complete(Unit)
                }
                "EOSE" -> if (rejected && seen.isEmpty()) done.completeExceptionally(InvalidRelayReply()) else done.complete(Unit)
                "CLOSED" -> done.completeExceptionally(InvalidRelayReply())
            }
        } catch (_: Exception) {
            done.completeExceptionally(InvalidRelayReply())
        }
    }
}

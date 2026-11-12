package app.marumaru

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.readText

actual val httpClient: HttpClient = HttpClient(Darwin) {
    engine { configureSession { setHTTPMaximumConnectionsPerHost(32) } }
    install(HttpTimeout) { requestTimeoutMillis = 30_000 }
    install(WebSockets)
}

actual fun platformFriendly(t: Throwable): String? = when (t) {
    is DarwinHttpRequestException -> "Couldn't reach the server. Check your connection."
    is io.ktor.client.plugins.HttpRequestTimeoutException -> "The server took too long to answer."
    else -> null
}

actual fun htmlToText(s: String): String = htmlText(s)

actual suspend fun nostrQueryOne(relay: String, filter: String): List<kotlinx.serialization.json.JsonElement> {
    val events = mutableListOf<kotlinx.serialization.json.JsonElement>()
    try {
        kotlinx.coroutines.withTimeout(12_000) {
            httpClient.webSocket(relay) {
                send(io.ktor.websocket.Frame.Text("""["REQ","q",$filter]"""))
                for (frame in incoming) {
                    val text = (frame as? io.ktor.websocket.Frame.Text)?.readText() ?: continue
                    val m = runCatching { json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray }.getOrNull() ?: continue
                    when (m[0].str) {
                        "EVENT" -> m.getOrNull(2)?.let { events += it }
                        "EOSE", "CLOSED" -> break
                    }
                }
            }
        }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        if (events.isEmpty()) throw e
    }
    return events.toList()
}

actual fun graphemes(text: String): Int = graphemeCount(text)

actual suspend fun nostrPublishOne(relay: String, event: kotlinx.serialization.json.JsonObject): String? = runCatching {
    val id = event["id"].str
    kotlinx.coroutines.withTimeoutOrNull(10_000) {
        var answer: String? = "no answer"
        httpClient.webSocket(relay) {
            send(io.ktor.websocket.Frame.Text(kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("EVENT")); add(event) }.toString()))
            for (frame in incoming) {
                val text = (frame as? io.ktor.websocket.Frame.Text)?.readText() ?: continue
                val m = runCatching { json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray }.getOrNull() ?: continue
                if (m[0].str == "OK" && m[1].str == id) { answer = if (m[2].bool) null else (m[3].str ?: "rejected"); break }
            }
        }
        answer
    } ?: "timed out"
}.getOrElse { it.message ?: "connection failed" }

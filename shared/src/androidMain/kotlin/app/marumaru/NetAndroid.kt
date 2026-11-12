package app.marumaru

import android.text.Html
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 256; maxRequestsPerHost = 32 }).build()

actual val httpClient: HttpClient = HttpClient(OkHttp) {
    engine { preconfigured = http }
}

actual fun platformFriendly(t: Throwable): String? = when (t) {
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "Couldn't reach the server. Check your connection."
    is java.io.InterruptedIOException -> "The server took too long to answer."
    is javax.net.ssl.SSLException -> "Couldn't connect to the server securely."
    is java.io.IOException -> "Couldn't reach the server."
    else -> null
}

actual fun htmlToText(s: String): String = Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString()

// Nostr relays over OkHttp's own WebSocket (Ktor's WebSockets don't receive anything in the shrunk release build).
actual suspend fun nostrQueryOne(relay: String, filter: String): List<kotlinx.serialization.json.JsonElement> {
    val events = java.util.Collections.synchronizedList(mutableListOf<kotlinx.serialization.json.JsonElement>()) // filled on OkHttp's socket thread
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()
    val ws = http.newWebSocket(okhttp3.Request.Builder().url(relay).build(), object : okhttp3.WebSocketListener() {
        override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
            webSocket.send("""["REQ","q",$filter]""")
        }

        override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
            val m = runCatching { json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray }.getOrNull() ?: return
            when (m[0].str) {
                "EVENT" -> m.getOrNull(2)?.let { events += it }
                "EOSE", "CLOSED" -> done.complete(Unit)
            }
        }

        override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) {
            done.completeExceptionally(t)
        }
    })
    try {
        kotlinx.coroutines.withTimeout(12_000) { done.await() }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        if (events.isEmpty()) throw e
    } finally {
        ws.close(1000, null)
    }
    return synchronized(events) { events.toList() }
}

actual fun graphemes(text: String): Int {
    val it = java.text.BreakIterator.getCharacterInstance().apply { setText(text) }
    var n = 0
    while (it.next() != java.text.BreakIterator.DONE) n++
    return n
}

actual suspend fun nostrPublishOne(relay: String, event: kotlinx.serialization.json.JsonObject): String? {
    val done = kotlinx.coroutines.CompletableDeferred<String?>()
    val id = event["id"].str
    val ws = http.newWebSocket(okhttp3.Request.Builder().url(relay).build(), object : okhttp3.WebSocketListener() {
        override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
            webSocket.send(kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("EVENT")); add(event) }.toString())
        }

        override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
            val m = runCatching { json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray }.getOrNull() ?: return
            if (m[0].str == "OK" && m[1].str == id) done.complete(if (m[2].bool) null else (m[3].str ?: "rejected"))
        }

        override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) {
            done.complete(t.message ?: "connection failed")
        }
    })
    return try {
        kotlinx.coroutines.withTimeoutOrNull(10_000) { done.await() } ?: "timed out"
    } finally {
        ws.close(1000, null)
    }
}

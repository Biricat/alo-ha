package app.marumaru

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 256; maxRequestsPerHost = 32 }).build()

/** Clients that keep cookies, one per named web session ([Req.cookieSession]). */
private val cookieClients = SafeMap<String, OkHttpClient>()

private class MemoryCookies : okhttp3.CookieJar {
    private val kept = java.util.concurrent.ConcurrentHashMap<String, okhttp3.Cookie>()
    override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) =
        cookies.forEach { c -> kept["${c.name}|${c.domain}|${c.path}"] = c }
    override fun loadForRequest(url: okhttp3.HttpUrl) = kept.values.filter { it.matches(url) }
}

private fun Body.toOkHttp(): RequestBody = when (this) {
    is Body.Bytes -> bytes.toRequestBody(type.toMediaType())
    is Body.Form -> FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
    is Body.Multipart -> MultipartBody.Builder().setType(MultipartBody.FORM).apply {
        fields.forEach { (k, v) -> addFormDataPart(k, v) }
        files.forEach { f -> addFormDataPart(f.field, f.name, f.file.toOkHttp()) }
    }.build()
}

/** A file streamed from its channel as it's sent, so a video is never all in memory. */
private fun Upload.toOkHttp() = object : RequestBody() {
    override fun contentType() = type.toMediaType()
    override fun contentLength() = size ?: -1
    override fun writeTo(sink: okio.BufferedSink) = runBlocking {
        val channel = open()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = channel.readAvailable(buffer, 0, buffer.size)
            if (n < 0) break
            sink.write(buffer, 0, n)
        }
    }
}

/** Blocking OkHttp calls on Dispatchers.IO, as the app made them before 0.4; cancelling interrupts the call. */
actual suspend fun request(r: Req, token: String?): Resp = runInterruptible(Dispatchers.IO) {
    val b = Request.Builder().url(r.url)
    if (r.headers.keys.none { it.equals("User-Agent", true) }) b.header("User-Agent", AppConfig.USER_AGENT)
    r.headers.forEach { (k, v) -> b.header(k, v) }
    token?.let { b.header("Authorization", auth(it)) }
    val body = r.body?.toOkHttp() ?: if (r.method in setOf("POST", "PUT", "PATCH")) ByteArray(0).toRequestBody() else null
    b.method(r.method, body)
    var client = r.cookieSession?.let { s -> cookieClients.getOrPut(s) { http.newBuilder().cookieJar(MemoryCookies()).build() } } ?: http
    r.timeoutMillis?.let { t -> client = client.newBuilder().callTimeout(t, TimeUnit.MILLISECONDS).build() }
    client.newCall(b.build()).execute().use { res ->
        val text = r.maxBytes?.let { max ->
            val source = res.body.source()
            source.request(max)
            source.buffer.readByteString(minOf(max, source.buffer.size)).utf8()
        } ?: res.body.string()
        Resp(res.code, text, res.headers.toMultimap(), res.request.url.toString())
    }
}

internal actual suspend fun nostrQueryOne(relay: String, filter: String): List<JsonElement> {
    val events = java.util.Collections.synchronizedList(mutableListOf<JsonElement>()) // filled on OkHttp's socket thread
    val done = CompletableDeferred<Unit>()
    val ws = http.newWebSocket(Request.Builder().url(relay).build(), object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("""["REQ","q",$filter]""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val m = runCatching { json.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
            when (m[0].str) {
                "EVENT" -> m.getOrNull(2)?.let { events += it }
                "EOSE", "CLOSED" -> done.complete(Unit)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            done.completeExceptionally(t)
        }
    })
    try {
        withTimeout(12_000) { done.await() }
    } catch (e: TimeoutCancellationException) {
        if (events.isEmpty()) throw e
    } finally {
        ws.close(1000, null)
    }
    return synchronized(events) { events.toList() }
}

actual suspend fun nostrPublishOne(relay: String, event: JsonObject): String? {
    val id = event["id"].str
    val done = CompletableDeferred<String?>()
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
        withTimeoutOrNull(10_000) { done.await() } ?: "timed out"
    } finally {
        ws.close(1000, null)
    }
}

actual fun platformFriendly(t: Throwable): UserText? = when (t) {
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> UserText.Str(Msg.Offline)
    is java.io.InterruptedIOException -> UserText.Str(Msg.Timeout)
    is javax.net.ssl.SSLException -> UserText.Str(Msg.Insecure)
    is java.io.IOException -> UserText.Str(Msg.Unreachable)
    else -> null
}

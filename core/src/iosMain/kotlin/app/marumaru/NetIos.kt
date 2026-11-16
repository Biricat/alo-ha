package app.marumaru

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.charset
import io.ktor.http.content.ByteArrayContent
import io.ktor.utils.io.charsets.decode
import io.ktor.utils.io.readBuffer
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.io.readByteArray
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray

private fun client(cookies: Boolean) = HttpClient(Darwin.create { configureSession { setHTTPMaximumConnectionsPerHost(32) } }) {
    install(io.ktor.client.plugins.HttpTimeout) { requestTimeoutMillis = AppConfig.REQUEST_TIMEOUT_MS }
    install(io.ktor.client.plugins.websocket.WebSockets)
    if (cookies) install(io.ktor.client.plugins.cookies.HttpCookies)
}

/** The one HTTP client on iOS: 30 s per request unless a request asks for longer, and WebSockets for Nostr relays. */
val httpClient = client(cookies = false)

/** Clients that keep cookies, one per named web session ([Req.cookieSession]). */
private val cookieClients = SafeMap<String, HttpClient>()

actual suspend fun request(r: Req, token: String?): Resp {
    val c = r.cookieSession?.let { s -> cookieClients.getOrPut(s) { client(cookies = true) } } ?: httpClient
    return c.prepareRequest(r.url) {
        method = HttpMethod.parse(r.method)
        r.timeoutMillis?.let { t -> timeout { requestTimeoutMillis = t } }
        if (r.headers.keys.none { it.equals("User-Agent", true) }) header(HttpHeaders.UserAgent, AppConfig.USER_AGENT)
        r.headers.forEach { (k, v) -> header(k, v) }
        token?.let { header(HttpHeaders.Authorization, auth(it)) }
        when (val b = r.body) {
            null -> {}
            is Body.Bytes -> setBody(ByteArrayContent(b.bytes, ContentType.parse(b.type)))
            is Body.Form -> setBody(FormDataContent(Parameters.build { b.fields.forEach { (k, v) -> append(k, v) } }))
            is Body.Multipart -> setBody(MultiPartFormDataContent(formData {
                b.fields.forEach { (k, v) -> append(k, v) }
                b.files.forEach { f ->
                    append(f.field, io.ktor.client.request.forms.ChannelProvider(f.file.size, f.file.open), Headers.build {
                        append(HttpHeaders.ContentType, f.file.type)
                        append(HttpHeaders.ContentDisposition, "filename=\"${f.name}\"")
                    })
                }
            }))
        }
    }.execute { res ->
        val channel = res.bodyAsChannel()
        val body = r.maxBytes?.let { channel.readBuffer(it) } ?: channel.readBuffer()
        val charset = res.charset()
        val text = if (charset == null || charset == io.ktor.utils.io.charsets.Charsets.UTF_8) body.readByteArray().decodeToString()
            else charset.newDecoder().decode(body)
        Resp(res.status.value, text, res.headers.entries().associate { it.key to it.value }, res.call.request.url.toString())
    }
}

internal actual suspend fun nostrQueryOne(relay: String, filter: String): List<JsonElement> {
    val events = mutableListOf<JsonElement>()
    try {
        withTimeout(12_000) {
            httpClient.webSocket(relay) {
                send(Frame.Text("""["REQ","q",$filter]"""))
                for (frame in incoming) {
                    val m = (frame as? Frame.Text)?.readText()?.let { runCatching { json.parseToJsonElement(it) as JsonArray }.getOrNull() } ?: continue
                    when (m[0].str) {
                        "EVENT" -> m.getOrNull(2)?.let { events += it }
                        "EOSE", "CLOSED" -> break
                    }
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
        if (events.isEmpty()) throw e
    }
    return events.toList()
}

actual suspend fun nostrPublishOne(relay: String, event: JsonObject): String? = runCatching {
    val id = event["id"].str
    withTimeoutOrNull(10_000) {
        var answer: String? = "no answer"
        httpClient.webSocket(relay) {
            send(Frame.Text(buildJsonArray { add(JsonPrimitive("EVENT")); add(event) }.toString()))
            for (frame in incoming) {
                val text = (frame as? Frame.Text)?.readText() ?: continue
                val m = runCatching { json.parseToJsonElement(text) as JsonArray }.getOrNull() ?: continue
                if (m[0].str == "OK" && m[1].str == id) { answer = if (m[2].bool) null else (m[3].str ?: "rejected"); break }
            }
        }
        answer
    } ?: "timed out"
}.getOrElse { it.message ?: "connection failed" }

actual fun platformFriendly(t: Throwable): UserText? = when (t) {
    is io.ktor.client.plugins.HttpRequestTimeoutException -> UserText.Str(Msg.Timeout)
    is DarwinHttpRequestException -> UserText.Str(Msg.Offline)
    else -> null
}

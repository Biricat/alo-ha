package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.prepareRequest
import io.ktor.http.charset
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readRemaining
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.charsets.decode
import kotlinx.io.readByteArray
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.content.ByteArrayContent

/** HTTP and relay plumbing shared by every network client. All calls block; run them on Dispatchers.IO. */

class HttpError(val code: Int, val body: String, message: String) : Exception(message)

/** The network engine: OkHttp on Android (many requests at once, many to the same server), Apple's networking on iOS. */
expect fun httpEngine(): io.ktor.client.engine.HttpClientEngine

/** The one HTTP client: 30 s per request unless a request asks for longer, and WebSockets for Nostr relays. */
val httpClient: HttpClient = HttpClient(httpEngine()) {
    install(io.ktor.client.plugins.HttpTimeout) { requestTimeoutMillis = AppConfig.REQUEST_TIMEOUT_MS }
    install(io.ktor.client.plugins.websocket.WebSockets)
}

/** A client that keeps cookies, for web sign-in sessions (Hubzilla). */
fun newCookieClient(): HttpClient = HttpClient(httpEngine()) {
    install(io.ktor.client.plugins.HttpTimeout) { requestTimeoutMillis = AppConfig.REQUEST_TIMEOUT_MS }
    install(io.ktor.client.plugins.cookies.HttpCookies)
}
val json = Json { ignoreUnknownKeys = true }


/** A request body. [Stream] is for big files (videos), written out as they're read. */
sealed class Body {
    class Bytes(val bytes: ByteArray, val type: String) : Body()
    class Form(val fields: List<Pair<String, String>>) : Body()
    class Multipart(val fields: List<Pair<String, String>>, val files: List<FilePart>) : Body()
}

class FilePart(val field: String, val name: String, val file: Upload)

/** A file to upload: its type, size if known, and its bytes, streamed from [open] when sent (a video is never all in memory). */
class Upload(val type: String, val size: Long? = null, val open: () -> io.ktor.utils.io.ByteReadChannel) {
    constructor(type: String, bytes: ByteArray) : this(type, bytes.size.toLong(), { io.ktor.utils.io.ByteReadChannel(bytes) })
}

fun String.toBody(type: String): Body = Body.Bytes(encodeToByteArray(), type)
fun ByteArray.toBody(type: String): Body = Body.Bytes(this, type)
fun jsonBody(o: JsonElement): Body = o.toString().toBody(JSON_TYPE)
fun formBody(vararg fields: Pair<String, String>): Body = Body.Form(fields.toList())
const val JSON_TYPE = "application/json"

/** One HTTP request, built the way the network clients describe them. */
class Req(val url: String) {
    var method = "GET"; private set
    var body: Body? = null; private set
    val headers = LinkedHashMap<String, String>()
    /** Longer than the usual 30 s (AI image descriptions). */
    var timeoutMillis: Long? = null
    /** Read at most this much of the answer (web pages for previews). */
    var maxBytes: Long? = null
    fun header(name: String, value: String) = apply { headers[name] = value }
    fun post(b: Body) = apply { method = "POST"; body = b }
    fun delete() = apply { method = "DELETE"; body = null }
    fun method(m: String, b: Body?) = apply { method = m; body = b }
}

/**
 * An answer; [url] is where it came from after redirects. Kept as bytes: JSON is read straight from them ([json]),
 * and [body] is made only when something asks for the text (a whole copy of every answer otherwise).
 */
class Resp(val code: Int, private val bytes: ByteArray, private val charset: io.ktor.utils.io.charsets.Charset?, val headers: Map<String, List<String>>, val url: String = "") {
    val body: String by lazy {
        if (charset == null || charset == io.ktor.utils.io.charsets.Charsets.UTF_8) bytes.decodeToString()
        else charset.newDecoder().decode(kotlinx.io.Buffer().apply { write(bytes) })
    }
    /** The answer as JSON, read from the bytes when they're UTF-8 (JSON's own encoding). */
    internal fun parseJson(): JsonElement =
        if (charset == null || charset == io.ktor.utils.io.charsets.Charsets.UTF_8) jsonFromBytes(bytes) else json.parseToJsonElement(body)
    internal val blank get() = bytes.all { it == ' '.code.toByte() || it == '\n'.code.toByte() || it == '\r'.code.toByte() || it == '\t'.code.toByte() }
    val ok get() = code in 200..299
    fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/** JSON parsed straight from UTF-8 bytes, without making the whole text first (JVM: a stream; elsewhere: the text). */
internal expect fun jsonFromBytes(bytes: ByteArray): JsonElement

/** Sends [r]. Cancelling the caller stops the request (a slow server never holds a wave up). */
suspend fun request(r: Req, token: String? = null): Resp =
    // Streamed and read once into bytes, then decoded in one pass: reading through the saved call and a text builder
    // copied every answer several times, and was most of what the app allocated while feeds arrived.
    httpClient.prepareRequest(r.url) {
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
        val bytes = (r.maxBytes?.let { channel.readBuffer(it) } ?: channel.readBuffer()).readByteArray()
        Resp(res.status.value, bytes, res.charset(), res.headers.entries().associate { it.key to it.value }, res.call.request.url.toString())
    }

/** The answer to [r] as JSON; a failure becomes an [HttpError] carrying the server's own message. */
suspend fun call(r: Req, token: String?): JsonElement = request(r, token).json()

/** [request] for JSON: the ported clients' one way to call a server. */
suspend fun Req.fetch(token: String? = null): JsonElement = request(this, token).json()

/** This answer as JSON; a failure becomes an [HttpError] carrying the server's own message. */
fun Resp.json(): JsonElement {
    val it = this
    if (!it.ok) {
        val parsed = runCatching { json.parseToJsonElement(it.body) }.getOrNull()
        val msg = parsed["message"].str ?: parsed["error_description"].str ?: parsed["error"].let { e -> e["message"].str ?: e.str }
        throw HttpError(it.code, it.body, msg ?: "HTTP ${it.code}")
    }
    return if (it.blank) JsonNull else it.parseJson()
}

/** A page's text (HTML, RSS), or an [HttpError]. */
suspend fun fetchText(r: Req): String = request(r).also { if (!it.ok) throw HttpError(it.code, it.body, "HTTP ${it.code}") }.body

suspend fun get(url: String, token: String? = null) = call(Req(url), token)

suspend fun post(url: String, body: JsonObject, token: String? = null, headers: Map<String, String> = emptyMap()) =
    call(Req(url).post(jsonBody(body)).apply { headers.forEach { (k, v) -> header(k, v) } }, token)

suspend fun postBytes(url: String, bytes: ByteArray, contentType: String, token: String?) = call(Req(url).post(bytes.toBody(contentType)), token)

suspend fun postForm(url: String, vararg fields: Pair<String, String>, token: String? = null) = call(Req(url).post(Body.Form(fields.toList())), token)

suspend fun postMultipart(url: String, fields: List<Pair<String, String>>, file: ByteArray, fileName: String, token: String?, fileField: String = "file") =
    postMultipart(url, fields, Upload("image/jpeg", file), fileName, token, fileField)

suspend fun postMultipart(url: String, fields: List<Pair<String, String>>, file: Upload, fileName: String, token: String?, fileField: String = "file") =
    call(Req(url).post(Body.Multipart(fields, listOf(FilePart(fileField, fileName, file)))), token)

/** GET that also returns the next page's URL from a Link header (Mastodon paginates follower lists this way). */
suspend fun getPaged(url: String, token: String? = null): Pair<JsonElement, String?> = request(Req(url), token).linkPaged()

/** [fetch] for lists paged through the Link header: the page and the next page's URL. */
suspend fun Req.fetchPage(token: String? = null): Pair<JsonElement, String?> = request(this, token).linkPaged()

private fun Resp.linkPaged(): Pair<JsonElement, String?> {
    if (!ok) throw HttpError(code, body, "HTTP $code")
    val next = header("Link")?.split(',')?.firstOrNull { l -> "rel=\"next\"" in l }?.substringAfter('<')?.substringBefore('>')
    return json.parseToJsonElement(body) to next
}

suspend fun delete(url: String, token: String?) = call(Req(url).delete(), token)

suspend fun send(url: String, method: String, body: Body?, token: String?) = call(Req(url).method(method, body), token)


/** Lemmy answers with codes ("couldnt_find_community"): as words. */


/** A token as its Authorization header: Bearer, except Hubzilla's password sign-in, which is stored as a whole Basic header. */
private fun auth(token: String) = if (token.startsWith("Basic ")) token else "Bearer $token"

fun query(vararg p: Pair<String, String>) = p.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
/** Form-encodes [s] the way HTML forms do: letters, digits and .-*_ as they are, spaces as +, everything else %XX of its UTF-8. */
fun enc(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = (b.toInt() and 0xFF)
        when {
            c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '.'.code || c == '-'.code || c == '*'.code || c == '_'.code -> append(c.toChar())
            c == ' '.code -> append('+')
            else -> { append('%'); append("0123456789ABCDEF"[c shr 4]); append("0123456789ABCDEF"[c and 15]) }
        }
    }
}

fun html(s: String?) = s?.let { htmlText(it) }.orEmpty()
fun ratio(e: JsonElement?): Float? {
    val w = e["width"].float
    val h = e["height"].float
    return if (w != null && h != null && h > 0) w / h else null
}
/** An ISO 8601 time from a server; one without an offset ("2026-11-09T10:00:00") is taken as UTC. */
fun time(s: String?): Instant = s?.trim()?.let { raw ->
    runCatching { Instant.parse(raw) }.recoverCatching { Instant.parse(raw + "Z") }.getOrNull()
} ?: Epoch

// ---------------- Nostr relays ----------------

val defaultRelays = listOf("wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net")

/** Relays read from and published to; editable in Settings. */
@kotlin.concurrent.Volatile var nostrRelays = defaultRelays

/** One REQ against the first relay that answers; returns events until EOSE (or what arrived before the timeout). */
/** Asks every relay at once; the first to answer is used and the rest are dropped, so a slow or dead relay holds nothing up. */
suspend fun nostrQuery(filter: String, relays: List<String> = nostrRelays): List<JsonElement> = kotlinx.coroutines.coroutineScope {
    val first = CompletableDeferred<List<JsonElement>>()
    var last: Throwable? = null
    val asking = relays.map { relay ->
        launch { runCatching { nostrQueryOne(relay, filter) }.onSuccess { first.complete(it) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) last = it } }
    }
    launch { asking.joinAll(); first.completeExceptionally(last ?: IllegalStateException("no relay answered")) }
    try { first.await() } finally { coroutineContext[kotlinx.coroutines.Job]?.cancelChildren() }
}

/** Every relay's answer to [filter], merged; for reading what you're about to replace. Fails only if no relay answered. */
suspend fun nostrQueryAll(filter: String, relays: List<String> = nostrRelays, auth: NostrAuth? = null): List<JsonElement> = kotlinx.coroutines.coroutineScope {
    val answers = relays.map { relay -> async { runCatching { nostrQueryOne(relay, filter, auth) } } }.awaitAll()
    answers.firstOrNull { it.isSuccess } ?: throw answers.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IllegalStateException("No relay answered.")
    answers.flatMap { it.getOrDefault(emptyList()) }
}

/**
 * [block]'s answer, or null only when the server says the thing doesn't exist (Bluesky's RecordNotFound, a 404).
 * Any other failure throws: a record about to be rewritten must never be mistaken for an empty one.
 */
inline fun <T> unlessMissing(block: () -> T): T? = try { block() } catch (e: HttpError) {
    if (e.code == 404 || "RecordNotFound" in e.body) null else throw e
}

/** One REQ against [relay]: the events it sends until EOSE (or what arrived before the timeout). */
/** Signs a relay's NIP-42 challenge: the kind-22242 event for (relay, challenge). */
typealias NostrAuth = (relay: String, challenge: String) -> JsonObject

private suspend fun nostrQueryOne(relay: String, filter: String, auth: NostrAuth? = null): List<JsonElement> {
    val events = mutableListOf<JsonElement>()
    try {
        withTimeout(12_000) {
            httpClient.webSocket(relay) {
                send(Frame.Text("""["REQ","q",$filter]"""))
                var authed = false
                for (frame in incoming) {
                    val m = (frame as? Frame.Text)?.readText()?.let { runCatching { json.parseToJsonElement(it) as JsonArray }.getOrNull() } ?: continue
                    when (m[0].str) {
                        "EVENT" -> m.getOrNull(2)?.let { events += it }
                        // NIP-42: DM relays serve private messages only to their recipient, signed in.
                        "AUTH" -> if (auth != null && !authed) {
                            val challenge = m.getOrNull(1).str ?: continue
                            send(Frame.Text(buildJsonArray { add(JsonPrimitive("AUTH")); add(auth(relay, challenge)) }.toString()))
                            authed = true
                        }
                        "OK" -> if (authed) send(Frame.Text("""["REQ","q",$filter]"""))
                        "CLOSED" -> if (!(auth != null && m.getOrNull(2).str.orEmpty().startsWith("auth-required"))) break
                        "EOSE" -> break
                    }
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
        if (events.isEmpty()) throw e
    }
    return events.toList()
}

fun jsonList(values: Collection<String>) = values.joinToString(",", "[", "]") { JsonPrimitive(it).toString() }

// Null-safe JSON navigation: missing keys and JSON nulls both become Kotlin null.
operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)?.takeUnless { it is JsonNull }
operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)?.takeUnless { it is JsonNull }
val JsonElement?.str get() = (this as? JsonPrimitive)?.contentOrNull
val JsonElement?.int get() = (this as? JsonPrimitive)?.intOrNull
val JsonElement?.float get() = (this as? JsonPrimitive)?.floatOrNull
val JsonElement?.bool get() = (this as? JsonPrimitive)?.booleanOrNull == true
val JsonElement?.list get() = (this as? JsonArray).orEmpty()

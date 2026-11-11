package app.marumaru

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import android.text.Html
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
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

/** HTTP and relay plumbing shared by every network client. All calls block; run them on Dispatchers.IO. */

class HttpError(val code: Int, val body: String, message: String) : Exception(message)

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
internal val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 256; maxRequestsPerHost = 32 }).build()
internal val json = Json { ignoreUnknownKeys = true }

internal fun get(url: String, token: String? = null) = call(Request.Builder().url(url), token)

internal fun post(url: String, body: JsonObject, token: String? = null, headers: Map<String, String> = emptyMap()) =
    call(Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType())).apply { headers.forEach { (k, v) -> header(k, v) } }, token)

internal fun postBytes(url: String, bytes: ByteArray, contentType: String, token: String?) =
    call(Request.Builder().url(url).post(bytes.toRequestBody(contentType.toMediaType())), token)

internal fun postForm(url: String, vararg fields: Pair<String, String>, token: String? = null) =
    call(Request.Builder().url(url).post(FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()), token)

internal fun postMultipart(url: String, fields: List<Pair<String, String>>, file: ByteArray, fileName: String, token: String?, fileField: String = "file") =
    postMultipart(url, fields, file.toRequestBody("image/jpeg".toMediaType()), fileName, token, fileField)

internal fun postMultipart(url: String, fields: List<Pair<String, String>>, file: RequestBody, fileName: String, token: String?, fileField: String = "file") = call(
    Request.Builder().url(url).post(
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .apply { fields.forEach { (k, v) -> addFormDataPart(k, v) } }
            .addFormDataPart(fileField, fileName, file)
            .build(),
    ),
    token,
)

/** GET that also returns the next page's URL from a Link header (Mastodon paginates follower lists this way). */
internal fun getPaged(url: String, token: String? = null): Pair<JsonElement, String?> {
    val b = Request.Builder().url(url).header("User-Agent", "MaruMaru/0.1 (Android)")
    token?.let { b.header("Authorization", auth(it)) }
    return http.newCall(b.build()).execute().use {
        val body = it.body.string()
        if (!it.isSuccessful) throw HttpError(it.code, body, "HTTP ${it.code}")
        val next = it.header("Link")?.split(',')?.firstOrNull { l -> "rel=\"next\"" in l }?.substringAfter('<')?.substringBefore('>')
        json.parseToJsonElement(body) to next
    }
}

internal fun delete(url: String, token: String?) = call(Request.Builder().url(url).delete(), token)

internal fun send(url: String, method: String, body: RequestBody?, token: String?) = call(Request.Builder().url(url).method(method, body), token)

internal fun call(b: Request.Builder, token: String?): JsonElement {
    // Callers that need their own (Wikipedia's policy) set it first; everyone else gets the default.
    if (b.build().header("User-Agent") == null) b.header("User-Agent", "MaruMaru/0.1 (Android)")
    token?.let { b.header("Authorization", auth(it)) }
    return http.newCall(b.build()).execute().use {
        val body = it.body.string()
        if (!it.isSuccessful) {
            val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val msg = parsed["message"].str ?: parsed["error_description"].str ?: parsed["error"].let { e -> e["message"].str ?: e.str }
            throw HttpError(it.code, body, msg ?: "HTTP ${it.code}")
        }
        if (body.isBlank()) JsonNull else json.parseToJsonElement(body)
    }
}

/** What went wrong, in words for people: never raw JSON, HTML or exception names. The app's own error("…") texts pass through. */
internal val Throwable.friendly: String get() = when (this) {
    is HttpError -> when (code) {
        401 -> "Sign in to see this."
        404, 410 -> "This isn't there anymore."
        429 -> "The server is busy. Try again in a minute."
        in 500..599 -> "The server is having trouble right now. Try again later."
        else -> message?.let(::humane)?.takeIf(::readable) ?: "The server turned this down."
    }
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "Couldn't reach the server. Check your connection."
    is java.io.InterruptedIOException -> "The server took too long to answer."
    is javax.net.ssl.SSLException -> "Couldn't connect to the server securely."
    is kotlinx.serialization.SerializationException -> "The server answered with something MaruMaru can't read."
    is java.io.IOException -> "Couldn't reach the server."
    is IllegalStateException, is IllegalArgumentException, is UnsupportedOperationException -> message?.takeIf(::readable) ?: "Something went wrong."
    else -> "Something went wrong."
}

/** Lemmy answers with codes ("couldnt_find_community"): as words. */
private fun humane(m: String) = if (Regex("[a-z0-9_]+").matches(m)) m.replace('_', ' ').replaceFirstChar { it.uppercase() } + "." else m

private fun readable(m: String) = m.isNotBlank() && m.length < 160 && m.none { it == '<' || it == '{' } && !m.startsWith("HTTP ") && "xception" !in m && "JSON" !in m

/** A token as its Authorization header: Bearer, except Hubzilla's password sign-in, which is stored as a whole Basic header. */
private fun auth(token: String) = if (token.startsWith("Basic ")) token else "Bearer $token"

internal fun query(vararg p: Pair<String, String>) = p.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
internal fun html(s: String?) = s?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString().trim() }.orEmpty()
internal fun ratio(e: JsonElement?): Float? {
    val w = e["width"].float
    val h = e["height"].float
    return if (w != null && h != null && h > 0) w / h else null
}
internal fun time(s: String?): Instant = s?.let { raw ->
    runCatching { OffsetDateTime.parse(raw).toInstant() }
        .recoverCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC) }
        .getOrNull()
} ?: Instant.EPOCH

// ---------------- Nostr relays ----------------

val defaultRelays = listOf("wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net")

/** Relays read from and published to; editable in Settings. */
@Volatile internal var nostrRelays = defaultRelays

/** One REQ against the first relay that answers; returns events until EOSE (or what arrived before the timeout). */
/** Asks every relay at once; the first to answer is used and the rest are dropped, so a slow or dead relay holds nothing up. */
internal suspend fun nostrQuery(filter: String, relays: List<String> = nostrRelays): List<JsonElement> = kotlinx.coroutines.coroutineScope {
    val first = CompletableDeferred<List<JsonElement>>()
    var last: Throwable? = null
    val asking = relays.map { relay ->
        launch { runCatching { nostrQueryOne(relay, filter) }.onSuccess { first.complete(it) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) last = it } }
    }
    launch { asking.joinAll(); first.completeExceptionally(last ?: IllegalStateException("no relay answered")) }
    try { first.await() } finally { coroutineContext[kotlinx.coroutines.Job]?.cancelChildren() }
}

/** Every relay's answer to [filter], merged; for reading what you're about to replace. Fails only if no relay answered. */
internal suspend fun nostrQueryAll(filter: String, relays: List<String> = nostrRelays): List<JsonElement> = kotlinx.coroutines.coroutineScope {
    val answers = relays.map { relay -> async { runCatching { nostrQueryOne(relay, filter) } } }.awaitAll()
    answers.firstOrNull { it.isSuccess } ?: throw answers.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IllegalStateException("No relay answered.")
    answers.flatMap { it.getOrDefault(emptyList()) }
}

/**
 * [block]'s answer, or null only when the server says the thing doesn't exist (Bluesky's RecordNotFound, a 404).
 * Any other failure throws: a record about to be rewritten must never be mistaken for an empty one.
 */
internal fun <T> unlessMissing(block: () -> T): T? = try { block() } catch (e: HttpError) {
    if (e.code == 404 || "RecordNotFound" in e.body) null else throw e
}

private suspend fun nostrQueryOne(relay: String, filter: String): List<JsonElement> {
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

internal fun jsonList(values: Collection<String>) = values.joinToString(",", "[", "]") { JsonPrimitive(it).toString() }

// Null-safe JSON navigation: missing keys and JSON nulls both become Kotlin null.
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)?.takeUnless { it is JsonNull }
internal operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)?.takeUnless { it is JsonNull }
internal val JsonElement?.str get() = (this as? JsonPrimitive)?.contentOrNull
internal val JsonElement?.int get() = (this as? JsonPrimitive)?.intOrNull
internal val JsonElement?.float get() = (this as? JsonPrimitive)?.floatOrNull
internal val JsonElement?.bool get() = (this as? JsonPrimitive)?.booleanOrNull == true
internal val JsonElement?.list get() = (this as? JsonArray).orEmpty()

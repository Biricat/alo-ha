package app.marumaru.net

import app.marumaru.i18n.uiText
import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.platform.htmlToText
import app.marumaru.platform.urlEncode
import kotlin.concurrent.Volatile
import app.marumaru.model.Epoch
import app.marumaru.config.AppConfig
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/** HTTP and relay plumbing shared by every network client. All calls block; run them on Dispatchers.IO. */

class HttpError(val code: Int, val body: String, message: String, val retryAfter: String? = null) : Exception(message)

val json = Json { ignoreUnknownKeys = true }

fun get(url: String, token: String? = null, maxBytes: Long? = null, reader: kotlinx.coroutines.Job? = null) =
    call(Request.Builder().url(url).reader(reader), token, maxBytes)

fun post(url: String, body: JsonObject, token: String? = null, headers: Map<String, String> = emptyMap(),
    maxBytes: Long? = null, reader: kotlinx.coroutines.Job? = null) =
    call(Request.Builder().url(url).reader(reader).post(body.toString().toRequestBody("application/json".toMediaType())).apply { headers.forEach { (k, v) -> header(k, v) } }, token, maxBytes)

fun postBytes(url: String, bytes: ByteArray, contentType: String, token: String?) =
    call(Request.Builder().url(url).post(bytes.toRequestBody(contentType.toMediaType())), token)

fun postForm(url: String, vararg fields: Pair<String, String>, token: String? = null) =
    call(Request.Builder().url(url).post(FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()), token)

fun postMultipart(url: String, fields: List<Pair<String, String>>, file: ByteArray, fileName: String, token: String?, fileField: String = "file") =
    postMultipart(url, fields, file.toRequestBody("image/jpeg".toMediaType()), fileName, token, fileField)

fun postMultipart(url: String, fields: List<Pair<String, String>>, file: RequestBody, fileName: String, token: String?, fileField: String = "file") = call(
    Request.Builder().url(url).post(
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .apply { fields.forEach { (k, v) -> addFormDataPart(k, v) } }
            .addFormDataPart(fileField, fileName, file)
            .build(),
    ),
    token,
)

internal fun sameHttpsOrigin(first: String, next: String): Boolean {
    fun authority(url: String): String {
        if (!url.startsWith("https://", true) || url.any { it <= ' ' || it == '\\' }) return ""
        return app.marumaru.model.serverAuthority(url.drop(8).substringBefore('/').substringBefore('?').substringBefore('#')).removeSuffix(":443")
    }
    val host = authority(first)
    return host.isNotEmpty() && authority(next) == host
}

/** GET that also returns the next page's URL from a Link header (Mastodon paginates follower lists this way). */
fun getPaged(url: String, token: String? = null): Pair<JsonElement, String?> {
    val b = Request.Builder().url(url).header("User-Agent", AppConfig.USER_AGENT)
    token?.let { b.header("Authorization", auth(it)) }
    return execute(b.build()).use {
        val body = it.body.string()
        if (!it.isSuccessful) throw HttpError(it.code, body, "HTTP ${it.code}")
        val next = it.header("Link")?.split(',')?.firstOrNull { l -> "rel=\"next\"" in l }?.substringAfter('<')?.substringBefore('>')
        json.parseToJsonElement(body) to next?.takeIf { candidate -> sameHttpsOrigin(url, candidate) }
    }
}

fun delete(url: String, token: String?) = call(Request.Builder().url(url).delete(), token)

fun send(url: String, method: String, body: RequestBody?, token: String?) = call(Request.Builder().url(url).method(method, body), token)

fun call(b: Request.Builder, token: String?, maxBytes: Long? = null): JsonElement {
    // Callers that need their own (Wikipedia's policy) set it first; everyone else gets the default.
    if (b.build().header("User-Agent") == null) b.header("User-Agent", AppConfig.USER_AGENT)
    token?.let { b.header("Authorization", auth(it)) }
    return readJson(maxBytes) { limit -> execute(b.build(), limit) }
}

internal class ResponseTooLarge : Exception()

/** Read one extra byte so even a valid JSON prefix of a longer response is rejected. */
internal inline fun readJson(maxBytes: Long?, read: (Long?) -> Response): JsonElement {
    require(maxBytes == null || maxBytes in 0L until Int.MAX_VALUE.toLong())
    return read(maxBytes?.plus(1)).use {
        val body = it.body.string()
        // Each UTF-16 unit takes at most three UTF-8 bytes. Only count bytes near the limit.
        if (maxBytes != null && body.length * 3L > maxBytes &&
            (body.length > maxBytes || body.encodeToByteArray().size > maxBytes)) throw ResponseTooLarge()
        if (!it.isSuccessful) {
            val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val msg = parsed["message"].str ?: parsed["error_description"].str ?: parsed["error"].let { e -> e["message"].str ?: e.str }
            throw HttpError(it.code, body, msg ?: "HTTP ${it.code}", it.header("Retry-After"))
        }
        if (body.isBlank()) JsonNull else json.parseToJsonElement(body)
    }
}

/** What went wrong, in words for people: never raw JSON, HTML or exception names. The app's own error("…") texts pass through. */
val Throwable.friendly: String get() = when (this) {
    is HttpError -> when (code) {
        401 -> uiText.signInRequired
        404, 410 -> uiText.noLongerAvailable
        429 -> uiText.rateLimited
        in 500..599 -> uiText.serverTrouble
        else -> message?.let(::humane)?.takeIf(::readable) ?: uiText.rejected
    }
    else -> networkProblem() ?: when (this) {
        is kotlinx.serialization.SerializationException -> uiText.unreadableResponse(Brand.NAME)
        is IllegalStateException, is IllegalArgumentException, is UnsupportedOperationException -> message?.takeIf(::readable) ?: uiText.genericError
        else -> uiText.genericError
    }
}

/** Lemmy answers with codes ("couldnt_find_community"): as words. */
private fun humane(m: String) = if (Regex("[a-z0-9_]+").matches(m)) m.replace('_', ' ').replaceFirstChar { it.uppercase() } + "." else m

private fun readable(m: String) = m.isNotBlank() && m.length < 160 && m.none { it == '<' || it == '{' } && !m.startsWith("HTTP ") && "xception" !in m && "JSON" !in m

/** A token as its Authorization header: Bearer, except Hubzilla's password sign-in, which is stored as a whole Basic header. */
private fun auth(token: String) = if (token.startsWith("Basic ")) token else "Bearer $token"

fun query(vararg p: Pair<String, String>) = p.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
fun enc(s: String): String = urlEncode(s)
fun html(s: String?) = s?.let { htmlToText(it).trim() }.orEmpty()
fun ratio(e: JsonElement?): Float? {
    val w = e["width"].float
    val h = e["height"].float
    return if (w != null && h != null && h > 0) w / h else null
}
/** An ISO 8601 time from a server; one without an offset ("2026-11-09T10:00:00", Lemmy) is taken as UTC. */
fun time(s: String?): Instant = s?.let { raw ->
    runCatching { Instant.parse(raw) }
        .recoverCatching { Instant.parse(raw + "Z") }
        .getOrNull()
} ?: Epoch

// ---------------- Nostr relays ----------------

val defaultRelays = Brand.relays

/** Relays read from and published to; editable in Settings. */
@Volatile var nostrRelays = defaultRelays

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

/** Read before replacing a record. An empty answer alongside unverified data is unsafe to overwrite. */
suspend fun nostrQueryAll(filter: String, relays: List<String> = nostrRelays): List<JsonElement> = kotlinx.coroutines.coroutineScope {
    val answers = relays.map { relay -> async { runCatching { nostrQueryOne(relay, filter) } } }.awaitAll()
    answers.firstOrNull { it.isSuccess } ?: throw answers.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IllegalStateException("No relay answered.")
    val events = answers.flatMap { it.getOrDefault(emptyList()) }
    if (events.isEmpty() && answers.any { it.exceptionOrNull() is InvalidRelayReply }) throw InvalidRelayReply()
    events
}

/**
 * [block]'s answer, or null only when the server says the thing doesn't exist (Bluesky's RecordNotFound, a 404).
 * Any other failure throws: a record about to be rewritten must never be mistaken for an empty one.
 */
fun <T> unlessMissing(block: () -> T): T? = try { block() } catch (e: HttpError) {
    if (e.code == 404 || "RecordNotFound" in e.body) null else throw e
}

private suspend fun nostrQueryOne(relay: String, filter: String): List<JsonElement> {
    val reply = RelayReply(filter)
    val ws = relaySocket(relay,
        onOpen = { webSocket -> webSocket.send("""["REQ","q",${reply.request}]""") },
        onMessage = reply::receive,
        onFailure = { t -> reply.done.completeExceptionally(t) },
    )
    try {
        withTimeout(AppConfig.RELAY_QUERY_TIMEOUT_MS) { reply.done.await() }
    } catch (e: TimeoutCancellationException) {
        if (reply.events.isEmpty()) throw e
    } finally {
        reply.done.cancel()
        ws.close()
    }
    return reply.events.toList()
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

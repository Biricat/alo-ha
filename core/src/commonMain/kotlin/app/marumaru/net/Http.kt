package app.marumaru.net

import kotlinx.coroutines.Job as ReadJob
import kotlinx.coroutines.ensureActive

/**
 * Requests and responses in OkHttp's shape (same names), so the network code reads as it always has; each platform
 * sends them: OkHttp on Android, URLSession (Ktor) on iOS. Everything here blocks; run it on Dispatchers.IO.
 */
class Request private constructor(
    val url: String,
    val method: String,
    val headers: List<Pair<String, String>>,
    val body: RequestBody?,
    /** Longer than the usual limit (AI replies). */
    val callTimeoutSeconds: Long?,
    internal val reader: ReadJob?,
    internal val followRedirects: Boolean,
) {
    fun header(name: String): String? = headers.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second

    class Builder {
        private var url = ""
        private var method = "GET"
        private val headers = mutableListOf<Pair<String, String>>()
        private var body: RequestBody? = null
        private var timeout: Long? = null
        private var reader: ReadJob? = null
        private var redirects = true
        fun noRedirects() = apply { redirects = false }
        internal fun reader(job: ReadJob?) = apply { reader = job }

        fun url(url: String) = apply { this.url = url }
        /** Sets [name], replacing any value it had (OkHttp's header()). */
        fun header(name: String, value: String) = apply { headers.removeAll { it.first.equals(name, ignoreCase = true) }; headers += name to value }
        fun post(body: RequestBody) = method("POST", body)
        fun delete() = method("DELETE", null)
        fun method(method: String, body: RequestBody?) = apply { this.method = method; this.body = body }
        fun callTimeout(seconds: Long) = apply { timeout = seconds }
        // Only public reads may follow a redirect. Bodies can carry a password or session token.
        fun build() = Request(url, method, headers.toList(), body, timeout, reader,
            redirects && method == "GET" && body == null &&
                headers.none { it.first.equals("Authorization", true) || it.first.equals("Cookie", true) })
    }
}

/**
 * A synchronous transfer cannot wait for its caller's job to finish before stopping.
 * A child with no work of its own gets cancellation immediately, even during a blocking
 * read. Detach it on every exit. Only timeline reads opt in, never writes or token renewal.
 */
internal inline fun <T> Request.whileReading(crossinline cancel: () -> Unit, read: () -> T): T {
    val owner = reader ?: return read()
    owner.ensureActive()
    val signal = ReadJob(owner)
    signal.invokeOnCompletion { cause -> if (cause != null) cancel() }
    try {
        owner.ensureActive()
        return read()
    } finally {
        signal.complete()
        // Map a cancelled socket's IOException back to coroutine cancellation.
        owner.ensureActive()
    }
}

/**
 * What a request sends: [bytes], a form, multipart [parts], or [native], a platform body passed through as it is
 * (a video streamed from storage on Android).
 */
class RequestBody(
    val contentType: String?,
    val bytes: ByteArray? = null,
    val form: List<Pair<String, String>>? = null,
    val parts: List<Part>? = null,
    val native: Any? = null,
) {
    /** A multipart field: a [value], or a file [body] named [fileName]. */
    class Part(val name: String, val value: String?, val fileName: String?, val body: RequestBody?)

    companion object {
        val EMPTY = RequestBody(null, ByteArray(0))
    }
}

/** As OkHttp does it: text is UTF-8, and a media type without a charset gets "; charset=utf-8". */
fun String.toRequestBody(contentType: String? = null) =
    RequestBody(contentType?.let { if ("charset=" in it.lowercase()) it else "$it; charset=utf-8" }, encodeToByteArray())
fun ByteArray.toRequestBody(contentType: String? = null) = RequestBody(contentType, this)
/** Media types are plain strings here. */
fun String.toMediaType(): String = this
fun String.toMediaTypeOrNull(): String? = this

class FormBody {
    class Builder {
        private val fields = mutableListOf<Pair<String, String>>()
        fun add(name: String, value: String) = apply { fields += name to value }
        fun build() = RequestBody("application/x-www-form-urlencoded", form = fields.toList())
    }
}

class MultipartBody {
    class Builder {
        private var type = FORM
        private val parts = mutableListOf<RequestBody.Part>()
        fun setType(type: String) = apply { this.type = type }
        fun addFormDataPart(name: String, value: String) = apply { parts += RequestBody.Part(name, value, null, null) }
        fun addFormDataPart(name: String, fileName: String?, body: RequestBody) = apply { parts += RequestBody.Part(name, null, fileName, body) }
        fun build() = RequestBody(type, parts = parts.toList())
    }

    companion object {
        const val FORM = "multipart/form-data"
    }
}

/** A finished response; [request] holds the final URL after redirects. */
class Response(
    val code: Int,
    val request: FinalRequest,
    val body: ResponseBody,
    private val headers: (String) -> String?,
) : AutoCloseable {
    val isSuccessful get() = code in 200..299
    fun header(name: String): String? = headers(name)
    override fun close() {}
}

class FinalRequest(val url: String)

class ResponseBody(private val text: String) {
    fun string() = text
}

internal const val DEFAULT_RESPONSE_BYTES = 8L * 1024 * 1024

/** Read a bounded prefix for previews. Without an explicit limit, reject oversized responses. */
expect fun execute(r: Request, maxBytes: Long? = null): Response

/** A client that keeps cookies between requests (Hubzilla's web pages, signed in once). */
interface HttpSession {
    fun execute(r: Request): Response
}

expect fun cookieSession(): HttpSession

/** An open WebSocket to a Nostr relay. */
interface RelaySocket {
    fun send(text: String): Boolean
    fun close()
}

/** Opens a socket to [url]; the callbacks come on a background thread. */
expect fun relaySocket(url: String, onOpen: (RelaySocket) -> Unit, onMessage: (String) -> Unit, onFailure: (Throwable) -> Unit): RelaySocket

/** A network failure (no connection, timeout, TLS) in words for people, or null when [this] isn't one. */
expect fun Throwable.networkProblem(): String?

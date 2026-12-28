package app.marumaru.net

import app.marumaru.i18n.uiText
import app.marumaru.config.AppConfig
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
val http: OkHttpClient = OkHttpClient.Builder().callTimeout(AppConfig.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = AppConfig.MAX_REQUESTS; maxRequestsPerHost = AppConfig.MAX_REQUESTS_PER_SERVER }).build()

private fun RequestBody.toOkHttp(): okhttp3.RequestBody = native as? okhttp3.RequestBody
    ?: form?.let { f -> okhttp3.FormBody.Builder().apply { f.forEach { (k, v) -> add(k, v) } }.build() }
    ?: parts?.let { ps ->
        okhttp3.MultipartBody.Builder().setType(contentType!!.toMediaTypeOrNull()!!).apply {
            ps.forEach { p -> if (p.body != null) addFormDataPart(p.name, p.fileName, p.body.toOkHttp()) else addFormDataPart(p.name, p.value.orEmpty()) }
        }.build()
    }
    ?: bytes!!.toRequestBody(contentType?.toMediaTypeOrNull())

private fun Request.toOkHttp(): okhttp3.Request = okhttp3.Request.Builder().url(url).apply {
    headers.forEach { (k, v) -> header(k, v) }
    method(method, body?.toOkHttp())
}.build()

private fun OkHttpClient.send(r: Request, maxBytes: Long?): Response {
    val client = if (r.callTimeoutSeconds == null && r.followRedirects) this else newBuilder().apply {
        followRedirects(r.followRedirects)
        r.callTimeoutSeconds?.let { callTimeout(it, TimeUnit.SECONDS) }
    }.build()
    val call = client.newCall(r.toOkHttp())
    return r.whileReading(call::cancel) {
        call.execute().use { res ->
            val text = if (maxBytes == null) {
                if (res.body.source().request(DEFAULT_RESPONSE_BYTES + 1)) throw ResponseTooLarge()
                res.body.string()
            } else {
                val src = res.body.source()
                src.request(maxBytes)
                val bytes = src.buffer.snapshot().toByteArray().let { if (it.size > maxBytes) it.copyOf(maxBytes.toInt()) else it }
                String(bytes, Charsets.UTF_8)
            }
            val headers = res.headers
            Response(res.code, FinalRequest(res.request.url.toString()), ResponseBody(text)) { headers[it] }
        }
    }
}

/** Host tests can route their fixed loopback origin to an in-process server on an ephemeral port. */
internal val loopbackClient = ThreadLocal<OkHttpClient>()

actual fun execute(r: Request, maxBytes: Long?): Response {
    val local = if (r.url.startsWith("https://127.0.0.1/")) loopbackClient.get() else null
    return (local ?: http).send(r, maxBytes)
}

actual fun cookieSession(): HttpSession {
    val jar = object : CookieJar {
        val kept = mutableListOf<Cookie>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(kept) {
            for (cookie in cookies) {
                kept.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
                if (cookie.expiresAt > System.currentTimeMillis()) kept += cookie
            }
        }
        override fun loadForRequest(url: HttpUrl) = synchronized(kept) {
            kept.removeAll { it.expiresAt <= System.currentTimeMillis() }
            kept.filter { it.matches(url) }.sortedByDescending { it.path.length }
        }
    }
    val client = http.newBuilder().cookieJar(jar).build()
    return object : HttpSession {
        override fun execute(r: Request): Response = client.send(r, null)
    }
}

private fun WebSocket.relay() = object : RelaySocket {
    override fun send(text: String) = this@relay.send(text)
    override fun close() { this@relay.close(1000, null) }
}

private val relayClient by lazy { http.newBuilder().followRedirects(false).build() }

actual fun relaySocket(url: String, onOpen: (RelaySocket) -> Unit, onMessage: (String) -> Unit, onFailure: (Throwable) -> Unit): RelaySocket {
    require(isSecureRelay(url))
    return relayClient.newWebSocket(okhttp3.Request.Builder().url(url).build(), object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) = onOpen(webSocket.relay())
        override fun onMessage(webSocket: WebSocket, text: String) {
            // OkHttp delivers a complete message. Reject oversized input before parsing any JSON.
            if (text.length > RELAY_FRAME_BYTES) reject(webSocket) else onMessage(text)
        }
        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) = reject(webSocket)
        private fun reject(webSocket: WebSocket) {
            onFailure(InvalidRelayReply())
            webSocket.cancel()
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) = onFailure(t)
    }).relay()
}

actual fun Throwable.networkProblem(): String? = when (this) {
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> uiText.checkConnection
    is java.io.InterruptedIOException -> uiText.timeout
    is javax.net.ssl.SSLException -> uiText.connectionSecurity
    is java.io.IOException -> uiText.serverUnreachable
    else -> null
}

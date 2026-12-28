package app.marumaru.net

import app.marumaru.i18n.uiText
import app.marumaru.config.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSockets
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.readByteArray

/**
 * The engine's own threads. [execute] blocks a Dispatchers.IO thread per request (as OkHttp does on Android); if the
 * engine also needed Dispatchers.IO to deliver responses, a burst of requests (the whole-fediverse pass) would hold
 * every IO thread waiting for answers that can't be delivered, until timeouts.
 */
@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val engineThreads = kotlinx.coroutines.newFixedThreadPoolContext(4, "http")

private fun client(cookies: Boolean, redirects: Boolean = false) = HttpClient(Darwin.create {
    configureSession {
        URLCache = null
        setHTTPMaximumConnectionsPerHost(AppConfig.MAX_REQUESTS_PER_SERVER.toLong())
    }
    dispatcher = engineThreads
}) {
    followRedirects = redirects
    install(HttpTimeout) { requestTimeoutMillis = AppConfig.REQUEST_TIMEOUT_SECONDS * 1000 }
    install(WebSockets) { maxFrameSize = RELAY_FRAME_BYTES.toLong() }
    if (cookies) install(HttpCookies)
}

/** The one HTTP client on iOS: the same limits as OkHttp on Android, and WebSockets for Nostr relays. */
private val shared = client(cookies = false)
private val publicReads = client(cookies = false, redirects = true)

private suspend fun HttpClient.send(r: Request, maxBytes: Long?): Response = prepareRequest(r.url) {
    method = HttpMethod.parse(r.method)
    r.callTimeoutSeconds?.let { t -> timeout { requestTimeoutMillis = t * 1000 } }
    r.headers.forEach { (k, v) -> header(k, v) }
    r.body?.let { b ->
        when {
            b.form != null -> setBody(FormDataContent(Parameters.build { b.form.forEach { (k, v) -> append(k, v) } }))
            b.parts != null -> setBody(MultiPartFormDataContent(formData {
                b.parts.forEach { p ->
                    if (p.body == null) append(p.name, p.value.orEmpty())
                    else append(p.name, p.body.bytes ?: ByteArray(0), Headers.build {
                        p.body.contentType?.let { append(HttpHeaders.ContentType, it) }
                        append(HttpHeaders.ContentDisposition, "filename=\"${p.fileName.orEmpty()}\"")
                    })
                }
            }))
            else -> setBody(ByteArrayContent(b.bytes ?: ByteArray(0), b.contentType?.let(ContentType::parse) ?: ContentType.Application.OctetStream))
        }
    }
}.execute { res ->
    val channel = res.bodyAsChannel()
    val body = channel.readBuffer((maxBytes ?: (DEFAULT_RESPONSE_BYTES + 1)).toInt())
    if (maxBytes == null && body.size > DEFAULT_RESPONSE_BYTES) throw ResponseTooLarge()
    val charset = res.charset()
    val text = if (maxBytes != null || charset == null || charset == io.ktor.utils.io.charsets.Charsets.UTF_8) body.readByteArray().decodeToString()
        else charset.newDecoder().decode(body)
    val headers = res.headers
    Response(res.status.value, FinalRequest(res.call.request.url.toString()), ResponseBody(text)) { headers[it] }
}

// Blocking like OkHttp's execute(): callers are already on Dispatchers.IO, never the main thread.
actual fun execute(r: Request, maxBytes: Long?): Response = runBlocking {
    val transfer = checkNotNull(coroutineContext[kotlinx.coroutines.Job])
    r.whileReading({ transfer.cancel() }) { (if (r.followRedirects) publicReads else shared).send(r, maxBytes) }
}

actual fun cookieSession(): HttpSession {
    val c = client(cookies = true)
    return object : HttpSession {
        override fun execute(r: Request): Response = runBlocking { c.send(r, null) }
    }
}

private val sockets = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val relayClient by lazy { shared.config { followRedirects = false } }

actual fun relaySocket(url: String, onOpen: (RelaySocket) -> Unit, onMessage: (String) -> Unit, onFailure: (Throwable) -> Unit): RelaySocket {
    require(isSecureRelay(url))
    val outgoing = Channel<String>(1)
    val job = sockets.launch {
        runCatching {
            relayClient.webSocket(url) {
                launch { for (t in outgoing) send(Frame.Text(t)) }
                onOpen(object : RelaySocket {
                    override fun send(text: String) = outgoing.trySend(text).isSuccess
                    override fun close() { outgoing.close() }
                })
                for (frame in incoming) {
                    if (frame !is Frame.Text || frame.data.size > RELAY_FRAME_BYTES) throw InvalidRelayReply()
                    onMessage(frame.readText())
                }
            }
        }.onFailure { if (it !is kotlinx.coroutines.CancellationException) onFailure(it) }
    }
    return object : RelaySocket {
        override fun send(text: String) = outgoing.trySend(text).isSuccess
        override fun close() { outgoing.close(); job.cancel() }
    }
}

actual fun Throwable.networkProblem(): String? = when (this) {
    is HttpRequestTimeoutException -> uiText.timeout
    is DarwinHttpRequestException -> uiText.checkConnection
    else -> null
}

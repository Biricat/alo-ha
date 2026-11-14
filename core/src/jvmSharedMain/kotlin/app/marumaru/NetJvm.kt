package app.marumaru


import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import kotlinx.serialization.json.decodeFromStream

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
// Also the image loader's client (Coil).
val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 256; maxRequestsPerHost = 32 }).build()

// The same connections, without the 30 s cap: Ktor sets each request's timeout itself.
actual fun httpEngine(): io.ktor.client.engine.HttpClientEngine = OkHttp.create { preconfigured = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build() }

actual fun platformFriendly(t: Throwable): UserText? = when (t) {
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> UserText.Str(Msg.Offline)
    is java.io.InterruptedIOException -> UserText.Str(Msg.Timeout)
    is javax.net.ssl.SSLException -> UserText.Str(Msg.Insecure)
    is java.io.IOException -> UserText.Str(Msg.Unreachable)
    else -> null
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
internal actual fun jsonFromBytes(bytes: ByteArray): kotlinx.serialization.json.JsonElement =
    json.decodeFromStream(kotlinx.serialization.json.JsonElement.serializer(), bytes.inputStream())

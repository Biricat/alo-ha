package app.marumaru

import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

// Many requests at once, many to the same server (OkHttp's default is 5 per server): feeds ask servers in parallel.
// Also the image loader's client (Coil).
val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 256; maxRequestsPerHost = 32 }).build()

// The same connections, without the 30 s cap: Ktor sets each request's timeout itself.
actual fun httpEngine(): io.ktor.client.engine.HttpClientEngine = OkHttp.create { preconfigured = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build() }

actual fun platformFriendly(t: Throwable): String? = when (t) {
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "Couldn't reach the server. Check your connection."
    is java.io.InterruptedIOException -> "The server took too long to answer."
    is javax.net.ssl.SSLException -> "Couldn't connect to the server securely."
    is java.io.IOException -> "Couldn't reach the server."
    else -> null
}

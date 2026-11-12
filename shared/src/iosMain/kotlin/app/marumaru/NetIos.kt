package app.marumaru

import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException

actual fun httpEngine(): io.ktor.client.engine.HttpClientEngine = Darwin.create { configureSession { setHTTPMaximumConnectionsPerHost(32) } }

actual fun platformFriendly(t: Throwable): String? = when (t) {
    is DarwinHttpRequestException -> "Couldn't reach the server. Check your connection."
    else -> null
}

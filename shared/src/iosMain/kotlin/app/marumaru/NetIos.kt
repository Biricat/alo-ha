package app.marumaru

import app.marumaru.res.Res
import app.marumaru.res.*

import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException

actual fun httpEngine(): io.ktor.client.engine.HttpClientEngine = Darwin.create { configureSession { setHTTPMaximumConnectionsPerHost(32) } }

actual fun platformFriendly(t: Throwable): UserText? = when (t) {
    is DarwinHttpRequestException -> UserText.Str(Res.string.error_offline)
    else -> null
}

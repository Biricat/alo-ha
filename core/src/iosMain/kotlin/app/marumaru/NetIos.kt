package app.marumaru


import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException

actual fun httpEngine(): io.ktor.client.engine.HttpClientEngine = Darwin.create { configureSession { setHTTPMaximumConnectionsPerHost(32) } }

actual fun platformFriendly(t: Throwable): UserText? = when (t) {
    is DarwinHttpRequestException -> UserText.Str(Msg.Offline)
    else -> null
}

internal actual fun jsonFromBytes(bytes: ByteArray): kotlinx.serialization.json.JsonElement = json.parseToJsonElement(bytes.decodeToString())

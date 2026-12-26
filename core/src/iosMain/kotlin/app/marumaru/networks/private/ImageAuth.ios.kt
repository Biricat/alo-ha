package app.marumaru.networks.private

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol

/** Ktor plugin for the image loader: adds the token for private-network hosts only, as Android's interceptor does. */
val ImageAuth = createClientPlugin("ImageAuth") {
    onRequest { req, _ ->
        PrivateNet.imageToken(req.url.host, req.url.protocol == URLProtocol.HTTPS)
            ?.takeIf { req.headers[HttpHeaders.Authorization] == null }
            ?.let { req.headers.append(HttpHeaders.Authorization, "Bearer $it") }
    }
}

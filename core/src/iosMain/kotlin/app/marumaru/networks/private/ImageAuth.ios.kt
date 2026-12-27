package app.marumaru.networks.private

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol

/** Ktor plugin for the image loader: adds the token for private-network hosts only, as Android's interceptor does. */
val ImageAuth = createClientPlugin("ImageAuth") {
    onRequest { req, _ ->
        val session = req.headers[PrivateNet.IMAGE_SESSION_HEADER]
        req.headers.remove(PrivateNet.IMAGE_SESSION_HEADER)
        PrivateNet.imageToken(req.url.host, req.url.port, req.url.protocol == URLProtocol.HTTPS, session)
            ?.takeIf { req.headers[HttpHeaders.Authorization] == null }
            ?.let { req.headers.append(HttpHeaders.Authorization, "Bearer $it") }
    }
}

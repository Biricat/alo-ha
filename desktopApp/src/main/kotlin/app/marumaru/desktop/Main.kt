package app.marumaru.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import app.marumaru.AccountStore
import app.marumaru.installUserText
import app.marumaru.Session
import app.marumaru.shared.MaruMaruApp

/** Browser sign-ins land on http://127.0.0.1:port/auth; each one is passed to the app. */
private val redirects = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

private fun listenForSignIns() {
    val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0)
    server.createContext("/auth") { ex ->
        val url = "http://127.0.0.1:${server.address.port}${ex.requestURI}"
        val page = "<!doctype html><meta charset=utf-8><title>MaruMaru</title><p style='font:16px system-ui;margin:3em'>Signed in. You can close this tab.".encodeToByteArray()
        ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        ex.sendResponseHeaders(200, page.size.toLong())
        ex.responseBody.use { it.write(page) }
        redirects.tryEmit(url)
    }
    server.start()
    app.marumaru.REDIRECT_URI = "http://127.0.0.1:${server.address.port}/auth"
}

fun main() = application {
    if (Session.store == null) {
        Session.store = AccountStore(app.marumaru.DesktopAccountVault())
        listenForSignIns()
        installUserText()
        // Pictures through the app's own HTTP client, cached on disk like the phones.
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory()) }.diskCache { app.marumaru.imageDiskCache() }.build()
        }
    }
    // Resizable from phone width up, so every screen is checked at each size as it moves (step 7).
    Window(onCloseRequest = ::exitApplication, title = "MaruMaru", state = rememberWindowState(width = 1100.dp, height = 800.dp)) {
        MaruMaruApp(app.marumaru.DesktopAppHost(), redirects)
    }
}

package app.marumaru.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Tray

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import app.marumaru.AccountStore
import app.marumaru.installUserText
import app.marumaru.Session
import app.marumaru.shared.AppCommand
import app.marumaru.shared.MaruMaruApp

/** Browser sign-ins land on http://127.0.0.1:port/auth; each one is passed to the app. */
private val redirects = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
private val commands = kotlinx.coroutines.flow.MutableSharedFlow<AppCommand>(extraBufferCapacity = 4)
private val isMac = "mac" in System.getProperty("os.name").lowercase()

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
    var visible by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    // MaruMaru's mark: a white circle.
    val mark = androidx.compose.runtime.remember {
        object : androidx.compose.ui.graphics.painter.Painter() {
            override val intrinsicSize = androidx.compose.ui.geometry.Size(32f, 32f)
            override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() { drawCircle(androidx.compose.ui.graphics.Color.White, radius = size.minDimension * 0.42f) }
        }
    }
    // New notifications go to the system's list through the tray, and into the open inbox.
    val tray = androidx.compose.ui.window.rememberTrayState()
    val host = androidx.compose.runtime.remember {
        app.marumaru.DesktopAppHost(
            notify = { title, text -> tray.sendNotification(androidx.compose.ui.window.Notification(title, text)) },
            inbox = { commands.tryEmit(AppCommand.Inbox) },
        )
    }
    Tray(icon = mark, state = tray, tooltip = "MaruMaru", onAction = { visible = true }) {
        Item("Open MaruMaru", onClick = { visible = true })
        Item("New post", onClick = { visible = true; commands.tryEmit(AppCommand.NewPost) })
        Separator()
        Item("Quit", onClick = ::exitApplication)
    }
    // Resizable from phone width up; closing the window keeps MaruMaru in the tray.
    Window(onCloseRequest = { visible = false }, visible = visible, title = "MaruMaru", icon = mark, state = rememberWindowState(width = 1100.dp, height = 800.dp)) {
        MenuBar {
            Menu("File") {
                Item("New post", shortcut = androidx.compose.ui.input.key.KeyShortcut(androidx.compose.ui.input.key.Key.N, meta = isMac, ctrl = !isMac)) { commands.tryEmit(AppCommand.NewPost) }
                Separator()
                Item("Quit", onClick = ::exitApplication)
            }
            Menu("View") {
                Item("Refresh", shortcut = androidx.compose.ui.input.key.KeyShortcut(androidx.compose.ui.input.key.Key.R, meta = isMac, ctrl = !isMac)) { commands.tryEmit(AppCommand.Refresh) }
                Item("Back") { commands.tryEmit(AppCommand.Back) }
            }
        }
        MaruMaruApp(host, redirects, commands)
    }
}

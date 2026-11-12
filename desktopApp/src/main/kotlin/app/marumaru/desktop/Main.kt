package app.marumaru.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import app.marumaru.AccountStore
import app.marumaru.SessionAccountVault
import app.marumaru.installUserText
import app.marumaru.Session
import app.marumaru.shared.MaruMaruApp

fun main() = application {
    if (Session.store == null) {
        Session.store = AccountStore(SessionAccountVault())
        installUserText()
        // Pictures through the app's own HTTP client, cached on disk like the phones.
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory()) }.diskCache { app.marumaru.imageDiskCache() }.build()
        }
    }
    // Resizable from phone width up, so every screen is checked at each size as it moves (step 7).
    Window(onCloseRequest = ::exitApplication, title = "MaruMaru", state = rememberWindowState(width = 1100.dp, height = 800.dp)) {
        MaruMaruApp(app.marumaru.DesktopAppHost())
    }
}

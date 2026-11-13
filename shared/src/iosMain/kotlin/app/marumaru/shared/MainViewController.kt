package app.marumaru.shared

import androidx.compose.ui.window.ComposeUIViewController

/** What the iOS app shows: the shared Compose UI in a UIKit view controller. */
fun MainViewController() = ComposeUIViewController {
    if (app.marumaru.Session.store == null) { app.marumaru.Session.store = app.marumaru.AccountStore(app.marumaru.IosAccountVault()); app.marumaru.installUserText() }
    // Pictures come through the app's own HTTP client (Darwin engine).
    coil3.SingletonImageLoader.setSafe { ctx ->
        coil3.ImageLoader.Builder(ctx).components { add(coil3.network.ktor3.KtorNetworkFetcherFactory(httpClient = { app.marumaru.httpClient })) }
            .diskCache { app.marumaru.imageDiskCache() }.build()
    }
    MaruMaruApp(app.marumaru.IosAppHost(), redirects = Redirects.flow)
}

/** Sign-in redirects the app is opened with (SwiftUI's onOpenURL calls [open]). */
object Redirects {
    val flow = kotlinx.coroutines.flow.MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 4)
    fun open(url: String) { flow.tryEmit(url) }
}

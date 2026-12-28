package app.marumaru

import app.marumaru.networks.private.ImageAuth
import app.marumaru.ui.platform.withMediaCache
import app.marumaru.networks.private.PrivateNet
import app.marumaru.config.Brand
import app.marumaru.ui.state.Background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.viewmodel.compose.viewModel
import app.marumaru.platform.parseUrl
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import kotlinx.coroutines.channels.Channel

/** Links the app is opened with (SwiftUI's onOpenURL), waiting until the view model is there. */
private val links = Channel<String>(Channel.BUFFERED)

fun openUrl(url: String) { links.trySend(url) }

/** What the iOS app shows: the shared Compose UI in a UIKit view controller, as MainActivity hosts it on Android. */
fun MainViewController() = ComposeUIViewController {
    // The background checks, as AlohaApp sets them on Android.
    remember {
        Background.clearAlerts = IosBackground::clearAlerts
        Background.schedule = { inbox, guardOnly ->
            if (inbox || guardOnly) IosBackground.schedule() else IosBackground.cancel()
        }
    }
    // Pictures come through Ktor on URLSession, as the app's own requests do. Private networks may only serve them to
    // signed-in members.
    remember {
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).withMediaCache(ctx) {
                add(coil3.network.ktor3.KtorNetworkFetcherFactory(
                    httpClient = {
                        io.ktor.client.HttpClient(io.ktor.client.engine.darwin.Darwin) {
                            engine { configureSession { URLCache = null } }
                            install(ImageAuth)
                        }
                    },
                    cacheStrategy = { coil3.network.cachecontrol.CacheControlCacheStrategy() },
                ))
            }.build()
        }
    }
    val vm = viewModel { FeedViewModel() }
    LaunchedEffect(vm) {
        for (url in links) {
            val u = parseUrl(url) ?: continue
            // The same links MainActivity handles: browser sign-ins, and invites to a private network.
            if (u.host == "auth" && url.startsWith("${Brand.SCHEME}://")) vm.handleRedirect(url)
            if (u.host == "join" && (url.startsWith("${Brand.SCHEME}://") || url.startsWith("marumaru://"))) u.queryParameter("network")?.takeIf(PrivateNet::canAdd)?.let { n ->
                vm.push(Route.AddNetwork(n + (u.queryParameter("code")?.let { "?code=$it" } ?: "")))
            }
        }
    }
    App(vm, IosBackground.openInbox) { IosBackground.openInbox = null }
}

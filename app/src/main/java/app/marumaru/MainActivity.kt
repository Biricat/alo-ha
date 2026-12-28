package app.marumaru

import app.marumaru.networks.private.PrivateNet
import app.marumaru.config.Brand
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.marumaru.config.AppConfig
import app.marumaru.ui.screens.Pip
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.platform.withMediaCache
import app.marumaru.ui.state.Route
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val vm: FeedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Animated GIFs (and animated WebP) play instead of showing their first frame.
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).withMediaCache(ctx) {
                // Private networks may only serve pictures to signed-in members.
                // Many pictures at once, and many from the same server (OkHttp's default is 5 per server, which made
                // checks and scrolling queue behind each other).
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = {
                    okhttp3.OkHttpClient.Builder().dispatcher(okhttp3.Dispatcher().apply { maxRequests = AppConfig.MAX_REQUESTS; maxRequestsPerHost = AppConfig.MAX_REQUESTS_PER_SERVER })
                        .addInterceptor(app.marumaru.networks.private.imageAuth).build()
                }, cacheStrategy = { coil3.network.cachecontrol.CacheControlCacheStrategy() }))
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
            }.build()
        }
        Pip.activity = java.lang.ref.WeakReference(this)
        if (savedInstanceState == null) handleAuthRedirect(intent)
        consumeNotification(intent)
        setContent { App(vm, openInbox) { openInbox = null } }
    }

    // Going home while a video is open floats it (picture in picture).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Pip.enter()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.active = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthRedirect(intent)
        consumeNotification(intent)
    }

    private var openInbox by androidx.compose.runtime.mutableStateOf<String?>(null)

    private fun consumeNotification(intent: Intent?) {
        if (intent?.getStringExtra("tab") != "inbox") return
        openInbox = intent.getStringExtra("target").orEmpty()
        intent.removeExtra("tab")
        intent.removeExtra("target")
    }

    private fun handleAuthRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if ((uri.scheme == Brand.SCHEME && uri.host == "auth") ||
            (uri.scheme == "https" && Brand.ANDROID_AUTH_HOST.isNotEmpty() && uri.host == Brand.ANDROID_AUTH_HOST)) {
            vm.handleRedirect(uri.toString())
        }
        if ((uri.scheme == Brand.SCHEME || uri.scheme == "marumaru") && uri.host == "join") uri.getQueryParameter("network")?.let(PrivateNet::invitedHost)?.let { n ->
            vm.push(Route.AddNetwork(n, fromInvite = true, code = uri.getQueryParameter("code")))
        }
    }
}

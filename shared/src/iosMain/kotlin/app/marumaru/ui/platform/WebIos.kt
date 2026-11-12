package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.addValue
import platform.UIKit.UIApplication
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration

actual fun openExternally(url: String) {
    NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any?>(), null) }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) = UIKitView(
    factory = {
        val config = WKWebViewConfiguration().apply { allowsInlineMediaPlayback = true; mediaTypesRequiringUserActionForPlayback = 0u }
        WKWebView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = config).apply {
            // YouTube refuses embeds without a referrer (error 153), so the player is asked for with one.
            val request = NSMutableURLRequest(uRL = NSURL.URLWithString("https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0")!!)
            request.addValue("https://marumaru.app/", forHTTPHeaderField = "Referer")
            loadRequest(request)
        }
    },
    modifier = modifier,
)

package app.marumaru

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

actual fun openExternally(url: String) {
    runCatching {
        AppContext.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) = AndroidView(
    factory = { ctx ->
        android.webkit.WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            webChromeClient = android.webkit.WebChromeClient()
            setBackgroundColor(android.graphics.Color.BLACK)
            // YouTube refuses embeds without a referrer (error 153), so the player is asked for with one.
            loadUrl("https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0", mapOf("Referer" to "https://marumaru.app/"))
        }
    },
    onRelease = { it.destroy() },
    modifier = modifier,
)

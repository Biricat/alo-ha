package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual fun openExternally(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

// shortcut: no web view on desktop until step 8; the video opens in the browser from its screen instead.
@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) {}

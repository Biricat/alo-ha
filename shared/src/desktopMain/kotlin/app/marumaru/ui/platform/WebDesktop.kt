package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual fun openExternally(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

// YouTube opens in the browser on computers (from the watch screen): a web view would mean bundling Chromium, and
// JavaFX's WebKit can't play YouTube's codecs reliably.
@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) {}

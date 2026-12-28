package app.marumaru.ui.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.DialogProperties
import platform.Foundation.dateWithTimeIntervalSinceNow

@Composable
actual fun smallestScreenWidthDp(): Int = LocalWindowInfo.current.containerSize.let { s ->
    (minOf(s.width, s.height) / LocalDensity.current.density).toInt()
}

// The sheet paints behind the home indicator and lets the dialog keep it above the keyboard.
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
actual val sheetDialogProperties = DialogProperties(
    usePlatformDefaultWidth = false, usePlatformInsets = false, useSoftwareKeyboardInset = true,
    animateTransition = false,
)

@Composable
actual fun imeVisible(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0

@Composable
internal actual fun rememberScreenReaderCheck(): () -> Boolean = { platform.UIKit.UIAccessibilityIsVoiceOverRunning() }

internal actual val keyDialogProperties = DialogProperties()

@Composable
internal actual fun canShowPrivateKey(): Boolean {
    val screen = platform.UIKit.UIScreen.mainScreen
    val captured = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(screen.captured) }
    androidx.compose.runtime.DisposableEffect(screen) {
        val center = platform.Foundation.NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            platform.UIKit.UIScreenCapturedDidChangeNotification, null, platform.Foundation.NSOperationQueue.mainQueue,
        ) { captured.value = screen.captured }
        captured.value = screen.captured
        onDispose { center.removeObserver(observer) }
    }
    return !captured.value
}

internal actual fun copyPrivateKey(text: String) {
    platform.UIKit.UIPasteboard.generalPasteboard.setItems(
        listOf(mapOf("public.utf8-plain-text" to text)),
        options = mapOf<Any?, Any>(
            platform.UIKit.UIPasteboardOptionLocalOnly to true,
            platform.UIKit.UIPasteboardOptionExpirationDate to platform.Foundation.NSDate.dateWithTimeIntervalSinceNow(60.0),
        ),
    )
}

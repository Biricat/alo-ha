package app.marumaru.ui.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.DialogProperties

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

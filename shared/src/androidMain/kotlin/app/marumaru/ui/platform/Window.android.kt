package app.marumaru.ui.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties

@Composable
actual fun smallestScreenWidthDp(): Int = LocalConfiguration.current.smallestScreenWidthDp

actual val sheetDialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = true,
)

@Composable
actual fun imeVisible(): Boolean = WindowInsets.isImeVisible

@Composable
internal actual fun rememberScreenReaderCheck(): () -> Boolean {
    val view = LocalView.current
    return androidx.compose.runtime.remember(view) {
        val accessibility = view.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        return@remember { accessibility?.isTouchExplorationEnabled == true }
    }
}

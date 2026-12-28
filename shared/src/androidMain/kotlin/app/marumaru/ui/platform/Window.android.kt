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

internal actual val keyDialogProperties = DialogProperties(
    securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn,
)

@Composable
internal actual fun canShowPrivateKey() = true

internal actual fun copyPrivateKey(text: String) {
    val clip = android.content.ClipData.newPlainText("", text)
    clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    val context = app.marumaru.platform.AppContext.context
    checkNotNull(context.getSystemService(android.content.ClipboardManager::class.java)).setPrimaryClip(clip)
}

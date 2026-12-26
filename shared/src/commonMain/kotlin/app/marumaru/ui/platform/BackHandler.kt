package app.marumaru.ui.platform

import androidx.compose.runtime.Composable

/** Back (gesture or button) while [enabled] runs [onBack]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

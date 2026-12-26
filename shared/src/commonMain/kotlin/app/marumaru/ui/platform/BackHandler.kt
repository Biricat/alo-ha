package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

/** Back (gesture or button) while [enabled] runs [onBack]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** The OS owns recognition and the release threshold. An empty flow is a regular Back press.
 * Completion commits the gesture. Cancellation keeps the current screen. */
@Composable
internal expect fun PredictiveBackHandler(onBack: suspend (Flow<Float>) -> Unit)

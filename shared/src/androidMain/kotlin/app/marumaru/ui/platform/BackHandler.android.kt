package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

@Composable
internal actual fun PredictiveBackHandler(onBack: suspend (Flow<Float>) -> Unit) =
    androidx.activity.compose.PredictiveBackHandler { events -> onBack(events.map { it.progress }) }

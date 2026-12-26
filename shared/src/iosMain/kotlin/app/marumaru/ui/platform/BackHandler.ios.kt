package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal actual fun PredictiveBackHandler(onBack: suspend (Flow<Float>) -> Unit) =
    androidx.compose.ui.backhandler.PredictiveBackHandler { events -> onBack(events.map { it.progress }) }

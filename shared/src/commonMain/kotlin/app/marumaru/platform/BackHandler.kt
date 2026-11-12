package app.marumaru

import androidx.compose.runtime.Composable

/** System back (Android's back gesture and button; iOS's own). */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

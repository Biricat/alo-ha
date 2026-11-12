package app.marumaru

import androidx.compose.runtime.Composable

// Desktop has no system back gesture; Escape and the window's back button come with step 8.
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {}

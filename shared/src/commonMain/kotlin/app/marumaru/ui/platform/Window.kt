package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

/** The window's smaller side in dp (Android's smallestScreenWidthDp): 720 and up is a tablet. */
@Composable
expect fun smallestScreenWidthDp(): Int

/** Dialog properties for the adaptive sheet. */
expect val sheetDialogProperties: DialogProperties

/** Whether the on-screen keyboard is showing. */
@Composable
expect fun imeVisible(): Boolean

/** Check when opening a sheet so a settings change cannot replace an open window. */
@Composable
internal expect fun rememberScreenReaderCheck(): () -> Boolean

internal expect val keyDialogProperties: DialogProperties

@Composable
internal expect fun canShowPrivateKey(): Boolean

internal expect fun copyPrivateKey(text: String)

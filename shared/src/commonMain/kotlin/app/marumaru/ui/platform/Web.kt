package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Hands a link straight to the system (an app or the browser), bypassing MaruMaru's own link handling. */
expect fun openExternally(url: String)

/** YouTube's own player for [id] (privacy-enhanced embed), playing at once. */
@Composable
expect fun YoutubePlayer(id: String, modifier: Modifier)

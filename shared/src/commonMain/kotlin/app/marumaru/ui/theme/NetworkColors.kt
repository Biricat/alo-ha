package app.marumaru.ui.theme

import app.marumaru.model.Network
import app.marumaru.net.get
import androidx.compose.ui.graphics.Color

/** The network's brand colour (was a property on [Network] before it moved to core, which has no UI). */
val Network.tint get() = Color(argb)

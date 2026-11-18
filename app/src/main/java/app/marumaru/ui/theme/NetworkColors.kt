package app.marumaru

import androidx.compose.ui.graphics.Color

/** The network's brand colour (was a property on [Network] before it moved to core, which has no UI). */
val Network.tint get() = Color(argb)

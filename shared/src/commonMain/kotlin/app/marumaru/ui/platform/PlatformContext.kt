package app.marumaru.ui.platform

import coil3.PlatformContext

/** Coil's context (the application on Android), for loading pictures outside a screen. */
expect fun platformContext(): PlatformContext

package app.marumaru.ui.platform

import app.marumaru.platform.AppContext
import coil3.PlatformContext

actual fun platformContext(): PlatformContext = AppContext.context

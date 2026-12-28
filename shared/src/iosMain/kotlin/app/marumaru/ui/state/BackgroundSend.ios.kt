@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.marumaru.ui.state

import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid

internal actual fun beginBackgroundSend(expire: () -> Unit): () -> Unit {
    val app = UIApplication.sharedApplication
    val id = app.beginBackgroundTaskWithName("Send post", expirationHandler = expire)
    return { if (id != UIBackgroundTaskInvalid) app.endBackgroundTask(id) }
}

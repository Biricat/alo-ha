@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.marumaru.ui.state

import app.marumaru.platform.cacheDir
import app.marumaru.platform.joinPath

internal actual fun pruneFeedFiles(keep: Set<String>) {
    val dir = joinPath(cacheDir(), "feeds")
    val files = platform.Foundation.NSFileManager.defaultManager
    // Previous translation files do not record which posts were private.
    files.removeItemAtPath(joinPath(app.marumaru.platform.filesDir(), "translations.json"), null)
    files.contentsOfDirectoryAtPath(dir, null)?.filterIsInstance<String>()?.forEach { name ->
        if (name.endsWith(".json") && name !in keep) files.removeItemAtPath(joinPath(dir, name), null)
    }
}

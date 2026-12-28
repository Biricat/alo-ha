package app.marumaru.ui.state

import app.marumaru.platform.cacheDir
import app.marumaru.platform.joinPath

internal actual fun pruneFeedFiles(keep: Set<String>) {
    // Previous translation files do not record which posts were private.
    java.io.File(app.marumaru.platform.filesDir(), "translations.json").delete()
    val dir = joinPath(cacheDir(), "feeds")
    java.io.File(dir).listFiles()?.forEach { file ->
        if (file.isFile && file.name.endsWith(".json") && file.name !in keep) file.delete()
    }
}

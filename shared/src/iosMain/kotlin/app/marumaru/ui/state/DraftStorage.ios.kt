package app.marumaru.ui.state

import app.marumaru.platform.KeyValues
import app.marumaru.platform.filesDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.readFileText
import app.marumaru.platform.writeFileText
import platform.Foundation.NSFileManager

internal actual fun draftStorage(prefs: KeyValues): DraftStorage {
    val path = joinPath(filesDir(), "drafts.json")
    return fileDraftStorage(
        readFile = { if (NSFileManager.defaultManager.fileExistsAtPath(path)) readFileText(path) else null },
        // writeFileText uses atomic replacement and throws on failure. The outbox cannot
        // advance past its review checkpoint until the replacement has succeeded.
        replace = { writeFileText(path, it) },
        legacy = { prefs.getString("drafts", null) },
        removeLegacy = { prefs.edit { remove("drafts") } },
    )
}

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ui.state

import app.marumaru.platform.KeyValues
import app.marumaru.platform.filesDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.writeFileText
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.*

private val manager get() = NSFileManager.defaultManager
private val mediaDir get() = joinPath(filesDir(), DraftMedia.FOLDER)
private val swept = MutableStateFlow(false)
private val protection = mapOf<Any?, Any?>(
    NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication,
)

/** Called on the picker provider's queue, before its temporary URL expires. */
internal fun copyDraftMedia(source: NSURL, name: String): String? {
    val directory = mediaDir
    if (!manager.createDirectoryAtPath(directory, true, protection, null)) return null
    val folder = NSURL.fileURLWithPath(directory)
    if (!folder.setResourceValue(NSNumber.numberWithBool(true), NSURLIsExcludedFromBackupKey, null)) return null
    val path = joinPath(directory, name)
    if (!manager.copyItemAtURL(source, NSURL.fileURLWithPath(path), null)) return null
    if (manager.setAttributes(protection, path, null)) return path
    manager.removeItemAtPath(path, null)
    return null
}

private fun readIndex(path: String): String? = memScoped {
    val failure = alloc<ObjCObjectVar<NSError?>>()
    val text = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, failure.ptr)
    // A protected or unreadable index must never look like an empty list during cleanup.
    if (text == null) {
        val reason = failure.value
        check(reason != null && reason.domain == NSCocoaErrorDomain && reason.code == NSFileReadNoSuchFileError)
    }
    text
}

internal actual fun draftStorage(prefs: KeyValues): DraftStorage {
    val path = joinPath(filesDir(), "drafts.json")
    return fileDraftStorage(
        readFile = { readIndex(path) },
        protection = DraftProtection(),
        // The outbox cannot advance past its checkpoint until atomic replacement succeeds.
        replace = { writeFileText(path, it) },
        legacy = { prefs.getString("drafts", null) },
        removeLegacy = { prefs.edit { remove("drafts") } },
        media = DraftMedia(
            directory = mediaDir,
            initialFiles = {
                // Recreating a view model in the same process can overlap an active picker.
                if (swept.compareAndSet(false, true)) {
                    manager.contentsOfDirectoryAtPath(mediaDir, null).orEmpty().filterIsInstance<String>()
                } else emptyList()
            },
            remove = { manager.removeItemAtPath(it, null) },
        ),
    )
}

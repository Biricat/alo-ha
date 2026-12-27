@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import app.marumaru.features.VideoAttachment
import app.marumaru.features.MediaFit
import app.marumaru.i18n.uiText
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.UIKit.UIGraphicsImageRendererFormat
import app.marumaru.net.RequestBody
import app.marumaru.ui.state.copyDraftMedia
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationSelectionOrdered
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.EOF
import platform.posix.fclose
import platform.posix.ferror
import platform.posix.fgetc
import platform.posix.fopen
import platform.posix.fread

private fun removeCopy(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, null)
}

private class PickerDelegate(
    var kind: PickKind,
    var importing: ((() -> Unit)?) -> Unit,
    var onFailure: () -> Unit,
    var onPicked: (List<PickedFile>) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    var active = true
    private var pending: PickerImport? = null

    private fun cancel(batch: PickerImport) {
        if (pending !== batch) return
        pending = null
        batch.cancel()
        importing(null)
    }

    fun dispose() {
        active = false
        pending?.let(::cancel)
    }

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val results = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (!active || results.isEmpty()) return
        pending?.let(::cancel)
        val batch = PickerImport(results.size, ::removeCopy) { files ->
            pending = null
            importing(null)
            if (files.isNotEmpty()) onPicked(files)
            if (files.size != results.size) onFailure()
        }
        pending = batch
        importing { cancel(batch) }
        val draft = kind != PickKind.Image
        val type = if (kind == PickKind.Video) UTTypeMovie else UTTypeImage
        results.forEachIndexed { i, r ->
            // The provider owns the original and removes it when the callback returns.
            val progress = r.itemProvider.loadFileRepresentationForTypeIdentifier(type.identifier) { url, _ ->
                val copy = url?.let { u ->
                    val ext = u.pathExtension?.takeIf { it.matches(Regex("[a-zA-Z0-9]{1,12}")) }
                    val name = kotlin.uuid.Uuid.random().toString() + (ext?.let { ".$it" } ?: "")
                    if (draft) copyDraftMedia(u, name) else {
                        val dest = NSTemporaryDirectory() + name
                        if (NSFileManager.defaultManager.copyItemAtURL(u, NSURL.fileURLWithPath(dest), null)) dest else null
                    }
                }
                dispatch_async(dispatch_get_main_queue()) { batch.received(i, copy) }
            }
            batch.onCancel { progress.cancel() }
        }
    }
}

private fun readVideo(f: PickedFile): ByteArray {
    // A queued file can change after preflight. Check before allocation, then read directly
    // into the upload buffer and reject a truncated or longer file.
    val size = bufferedVideoSize(pickedSize(f)) ?: error(uiText.attachmentUnavailable)
    val file = fopen(f.ref, "rb") ?: error(uiText.attachmentUnavailable)
    try {
        val bytes = ByteArray(size)
        val read = bytes.usePinned { fread(it.addressOf(0), 1uL, size.toULong(), file) }
        check(read == size.toULong() && fgetc(file) == EOF && ferror(file) == 0) { uiText.attachmentUnavailable }
        return bytes
    } finally {
        fclose(file)
    }
}

@Composable
actual fun rememberPicker(
    kind: PickKind,
    max: Int,
    importing: ((() -> Unit)?) -> Unit,
    onFailure: () -> Unit,
    onPicked: (List<PickedFile>) -> Unit,
): () -> Unit {
    val delegate = remember { PickerDelegate(kind, importing, onFailure, onPicked) }
    DisposableEffect(delegate) {
        delegate.active = true
        onDispose { delegate.dispose() }
    }
    delegate.kind = kind
    delegate.importing = importing
    delegate.onFailure = onFailure
    delegate.onPicked = onPicked
    return {
        val config = PHPickerConfiguration().apply {
            setFilter(if (kind == PickKind.Video) PHPickerFilter.videosFilter else PHPickerFilter.imagesFilter)
            if (kind == PickKind.Images && max > 1) setSelection(PHPickerConfigurationSelectionOrdered)
            setSelectionLimit(max.toLong())
        }
        val picker = PHPickerViewController(config).apply { setDelegate(delegate) }
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
    }
}

actual fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray {
    val src = UIImage.imageWithContentsOfFile(f.ref) ?: error("unsupported image")
    val (w0, h0) = src.size.useContents { width to height }
    val longest = maxOf(w0, h0)
    var side = minOf(2048, longest.toInt())
    val format = UIGraphicsImageRendererFormat().apply { scale = 1.0 }
    while (side > 0) {
        val w = maxOf(1.0, w0 * side / longest)
        val h = maxOf(1.0, h0 * side / longest)
        // Drawing applies the source orientation. A scale of 1 keeps the cap in pixels on Retina screens.
        val img = UIGraphicsImageRenderer(size = CGSizeMake(w, h), format = format).imageWithActions {
            src.drawInRect(CGRectMake(0.0, 0.0, w, h))
        }
        var size = 0
        for (quality in 90 downTo 50 step 10) {
            val d = UIImageJPEGRepresentation(img, quality / 100.0) ?: error(uiText.imageCannotFit)
            size = d.length.toInt()
            if (size <= maxBytes) {
                return ByteArray(size).also { b -> b.usePinned { platform.posix.memcpy(it.addressOf(0), d.bytes, d.length) } }
            }
        }
        side = MediaFit.smallerSide(side, size, maxBytes) ?: break
    }
    error(uiText.imageCannotFit)
}

actual fun pickedSize(f: PickedFile): Long? =
    (NSFileManager.defaultManager.attributesOfItemAtPath(f.ref, null)?.get(NSFileSize) as? NSNumber)?.longLongValue

actual fun videoAttachment(f: PickedFile): VideoAttachment {
    val name = fileName(f) ?: "video"
    val type = videoContentType(name) { UTType.typeWithFilenameExtension(it)?.preferredMIMEType }
    return VideoAttachment(RequestBody(type, readVideo(f)), name)
}

actual fun fileName(f: PickedFile): String? = f.ref.substringAfterLast('/').ifBlank { null }

actual fun canReadAttachment(f: PickedFile, video: Boolean): Boolean {
    if (!NSFileManager.defaultManager.isReadableFileAtPath(f.ref)) return false
    val size = pickedSize(f)
    return if (video) bufferedVideoSize(size) != null else size != 0L
}

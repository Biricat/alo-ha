@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.marumaru.features.VideoAttachment
import app.marumaru.net.RequestBody
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfFile
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private class PickerDelegate(var kind: PickKind, var onPicked: (List<PickedFile>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val results = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (results.isEmpty()) return
        val type = if (kind == PickKind.Video) UTTypeMovie else UTTypeImage
        val got = arrayOfNulls<PickedFile>(results.size)
        var left = results.size
        results.forEachIndexed { i, r ->
            // The picker's file is gone once this block returns: copied to a temporary file first.
            r.itemProvider.loadFileRepresentationForTypeIdentifier(type.identifier) { url, _ ->
                val copy = url?.let { u ->
                    val dest = NSTemporaryDirectory() + kotlin.uuid.Uuid.random().toString() + "." + (u.pathExtension ?: "")
                    if (NSFileManager.defaultManager.copyItemAtURL(u, NSURL.fileURLWithPath(dest), null)) dest else null
                }
                dispatch_async(dispatch_get_main_queue()) {
                    got[i] = copy?.let(::PickedFile)
                    if (--left == 0) onPicked(got.filterNotNull())
                }
            }
        }
    }
}

private fun readFile(path: String): ByteArray {
    val d = NSData.dataWithContentsOfFile(path) ?: return ByteArray(0)
    return ByteArray(d.length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { platform.posix.memcpy(it.addressOf(0), d.bytes, d.length) } }
}

@Composable
actual fun rememberPicker(kind: PickKind, max: Int, onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val delegate = remember { PickerDelegate(kind, onPicked) }
    delegate.kind = kind
    delegate.onPicked = onPicked
    return {
        val config = PHPickerConfiguration().apply {
            setFilter(if (kind == PickKind.Video) PHPickerFilter.videosFilter else PHPickerFilter.imagesFilter)
            setSelectionLimit(max.toLong())
        }
        val picker = PHPickerViewController(config).apply { setDelegate(delegate) }
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
    }
}

actual fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray {
    val src = UIImage.imageWithContentsOfFile(f.ref) ?: error("unsupported image")
    val (w0, h0) = src.size.useContents { width to height }
    val scale = minOf(1.0, 2048.0 / maxOf(w0, h0))
    val w = w0 * scale
    val h = h0 * scale
    val img = UIGraphicsImageRenderer(CGSizeMake(w, h)).imageWithActions { _ -> src.drawInRect(CGRectMake(0.0, 0.0, w, h)) }
    var quality = 0.9
    while (true) {
        val d = UIImageJPEGRepresentation(img, quality) ?: error("couldn't encode the image")
        if (d.length.toInt() <= maxBytes || quality <= 0.4) {
            return ByteArray(d.length.toInt()).also { b -> b.usePinned { platform.posix.memcpy(it.addressOf(0), d.bytes, d.length) } }
        }
        quality -= 0.1
    }
}

// shortcut: the video is read into memory for upload; stream it from the file once the iOS client can.
actual fun videoAttachment(f: PickedFile): VideoAttachment = VideoAttachment(RequestBody("video/mp4", readFile(f.ref)), fileName(f) ?: "video.mp4")

actual fun fileName(f: PickedFile): String? = f.ref.substringAfterLast('/').ifBlank { null }

actual fun canReadAttachment(f: PickedFile): Boolean = NSFileManager.defaultManager.isReadableFileAtPath(f.ref)

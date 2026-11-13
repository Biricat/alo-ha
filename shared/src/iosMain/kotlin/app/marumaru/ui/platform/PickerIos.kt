package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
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

@OptIn(ExperimentalForeignApi::class)
private class PickerDelegate(var kind: PickKind, var onPicked: (List<PickedFile>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val results = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (results.isEmpty()) return
        val type = if (kind == PickKind.Images) UTTypeImage else UTTypeMovie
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
                    got[i] = copy?.let { path ->
                        val size = (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get("NSFileSize") as? Number)?.toLong()
                        val mime = if (kind == PickKind.Images) "image/jpeg" else "video/mp4"
                        // shortcut: the file is read into memory for upload; stream it once Ktor reads NSInputStream here.
                        PickedFile(path.substringAfterLast('/'), mime, size, path) { io.ktor.utils.io.ByteReadChannel(readFile(path)) }
                    }
                    if (--left == 0) onPicked(got.filterNotNull())
                }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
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
            setFilter(if (kind == PickKind.Images) PHPickerFilter.imagesFilter else PHPickerFilter.videosFilter)
            setSelectionLimit(max.toLong())
        }
        val picker = PHPickerViewController(config).apply { setDelegate(delegate) }
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual suspend fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
    val src = UIImage.imageWithContentsOfFile(f.preview as String) ?: error("unsupported image")
    val (w0, h0) = src.size.useContents { width to height }
    val scale = minOf(1.0, 2048.0 / maxOf(w0, h0))
    val w = w0 * scale
    val h = h0 * scale
    val img = UIGraphicsImageRenderer(CGSizeMake(w, h)).imageWithActions { _ -> src.drawInRect(CGRectMake(0.0, 0.0, w, h)) }
    var quality = 0.9
    while (true) {
        val d = UIImageJPEGRepresentation(img, quality) ?: error("couldn't encode the image")
        if (d.length.toInt() <= maxBytes || quality <= 0.4) {
            return@withContext ByteArray(d.length.toInt()).also { b -> b.usePinned { platform.posix.memcpy(it.addressOf(0), d.bytes, d.length) } }
        }
        quality -= 0.1
    }
    @Suppress("UNREACHABLE_CODE") ByteArray(0)
}

@androidx.compose.runtime.Composable
actual fun androidx.compose.ui.Modifier.dropFiles(onFiles: (List<PickedFile>) -> Unit): androidx.compose.ui.Modifier = this

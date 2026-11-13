package app.marumaru

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.ui.draganddrop.awtTransferable
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import java.awt.FileDialog
import java.awt.Frame
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

@Composable
actual fun rememberPicker(kind: PickKind, max: Int, onPicked: (List<PickedFile>) -> Unit): () -> Unit = {
    val d = FileDialog(null as Frame?, if (kind == PickKind.Images) "Choose photos" else "Choose a video", FileDialog.LOAD).apply {
        isMultipleMode = kind == PickKind.Images && max > 1
        setFilenameFilter { _, n -> n.substringAfterLast('.').lowercase() in if (kind == PickKind.Images) setOf("jpg", "jpeg", "png", "webp", "gif", "heic") else setOf("mp4", "mov", "webm", "mkv") }
        isVisible = true
    }
    onPicked(d.files.take(max).map { f ->
        val type = java.nio.file.Files.probeContentType(f.toPath()) ?: if (kind == PickKind.Images) "image/jpeg" else "video/mp4"
        PickedFile(f.name, type, f.length(), f.path) { f.inputStream().toByteReadChannel() }
    })
}

actual suspend fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
    val src = ImageIO.read(File(f.preview as String)) ?: error("unsupported image")
    val scale = minOf(1.0, 2048.0 / maxOf(src.width, src.height))
    val w = (src.width * scale).toInt().coerceAtLeast(1)
    val h = (src.height * scale).toInt().coerceAtLeast(1)
    val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB).apply {
        createGraphics().apply {
            setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(src, 0, 0, w, h, java.awt.Color.WHITE, null); dispose()
        }
    }
    var quality = 0.9f
    while (true) {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            writer.write(null, IIOImage(img, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality })
        }
        writer.dispose()
        if (out.size() <= maxBytes || quality <= 0.4f) return@withContext out.toByteArray()
        quality -= 0.1f
    }
    @Suppress("UNREACHABLE_CODE") ByteArray(0)
}

/** Pictures and videos dropped from Finder, Explorer or a Linux file manager. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
actual fun androidx.compose.ui.Modifier.dropFiles(onFiles: (List<PickedFile>) -> Unit): androidx.compose.ui.Modifier {
    val target = androidx.compose.runtime.remember(onFiles) {
        object : androidx.compose.ui.draganddrop.DragAndDropTarget {
            override fun onDrop(event: androidx.compose.ui.draganddrop.DragAndDropEvent): Boolean {
                val t = event.awtTransferable
                if (!t.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor)) return false
                @Suppress("UNCHECKED_CAST")
                val files = (t.getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor) as List<File>).filter { it.isFile }
                onFiles(files.map { f ->
                    val type = java.nio.file.Files.probeContentType(f.toPath()) ?: "application/octet-stream"
                    PickedFile(f.name, type, f.length(), f.path) { f.inputStream().toByteReadChannel() }
                })
                return files.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { true }, target = target)
}

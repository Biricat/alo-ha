package app.marumaru.ui.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import app.marumaru.features.VideoAttachment
import app.marumaru.platform.AppContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.ByteArrayOutputStream

@Composable
actual fun rememberPicker(kind: PickKind, max: Int, onPicked: (List<PickedFile>) -> Unit): () -> Unit = when (kind) {
    PickKind.Images -> {
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max)) { uris -> onPicked(uris.map { PickedFile(it.toString()) }) }
        ({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    }
    PickKind.Image, PickKind.Video -> {
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> onPicked(listOf(PickedFile(u.toString()))) } }
        val only = if (kind == PickKind.Image) ActivityResultContracts.PickVisualMedia.ImageOnly else ActivityResultContracts.PickVisualMedia.VideoOnly
        ({ pick.launch(PickVisualMediaRequest(only)) })
    }
}

actual fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray {
    val ctx = AppContext.context
    val uri = Uri.parse(f.ref)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    val bitmap = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error("unsupported image")
    var quality = 90
    while (true) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (out.size() <= maxBytes || quality <= 40) return out.toByteArray()
        quality -= 10
    }
}

actual fun fileName(f: PickedFile): String? =
    AppContext.context.contentResolver.query(Uri.parse(f.ref), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

/** Streams the picked video straight from storage into the upload. */
actual fun videoAttachment(f: PickedFile): VideoAttachment {
    val ctx = AppContext.context
    val uri = Uri.parse(f.ref)
    val type = ctx.contentResolver.getType(uri) ?: "video/mp4"
    val size = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
    val body = object : RequestBody() {
        override fun contentType() = type.toMediaTypeOrNull()
        override fun contentLength() = size
        override fun writeTo(sink: BufferedSink) {
            ctx.contentResolver.openInputStream(uri)!!.source().use { sink.writeAll(it) }
        }
    }
    return VideoAttachment(app.marumaru.net.RequestBody(type, native = body), fileName(f) ?: "video.mp4")
}

actual fun canReadAttachment(f: PickedFile): Boolean = runCatching {
    AppContext.context.contentResolver.openInputStream(Uri.parse(f.ref))?.use { it.read() >= 0 } == true
}.getOrDefault(false)

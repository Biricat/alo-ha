package app.marumaru.ui.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import app.marumaru.features.MediaFit
import app.marumaru.i18n.uiText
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
actual fun rememberPicker(
    kind: PickKind,
    max: Int,
    importing: ((() -> Unit)?) -> Unit,
    onFailure: () -> Unit,
    onPicked: (List<PickedFile>) -> Unit,
): () -> Unit = when (kind) {
    PickKind.Images -> {
        // Keep both launchers registered if a server limit changes while the picker is open.
        val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { onPicked(listOf(PickedFile(it.toString()))) }
        }
        val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))) { uris ->
            onPicked(uris.map { PickedFile(it.toString()) })
        }
        ({
            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (max == 1) single.launch(request) else multiple.launch(request)
        })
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
    val decoded = ctx.contentResolver.openInputStream(uri).use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("unsupported image")
    val orientation = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrNull()
    // The JPEG copy has no EXIF. Apply the source transform, including mirrored camera images.
    val transform = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }
    var bitmap = if (transform.isIdentity) decoded else
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
    if (bitmap !== decoded) decoded.recycle()
    try {
        while (true) {
            val out = ByteArrayOutputStream()
            for (quality in 90 downTo 50 step 10) {
                out.reset()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) { uiText.imageCannotFit }
                if (out.size() <= maxBytes) return out.toByteArray()
            }
            val longest = maxOf(bitmap.width, bitmap.height)
            val side = MediaFit.smallerSide(longest, out.size(), maxBytes) ?: error(uiText.imageCannotFit)
            val scaled = Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width * side / longest),
                maxOf(1, bitmap.height * side / longest), true)
            if (bitmap !== scaled) bitmap.recycle()
            bitmap = scaled
        }
    } finally {
        bitmap.recycle()
    }
}

actual fun pickedSize(f: PickedFile): Long? {
    val resolver = AppContext.context.contentResolver
    val uri = Uri.parse(f.ref)
    val reported = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it >= 0 } else null
        }
    }.getOrNull()
    if (reported != null && reported > 0) return reported
    // MediaStore and other providers can omit SIZE while still exposing the exact
    // length on the descriptor. Do not read an entire video to measure a stream.
    return runCatching {
        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { bytes -> bytes >= 0 } }
    }.getOrNull() ?: reported
}

actual fun fileName(f: PickedFile): String? = runCatching {
    AppContext.context.contentResolver.query(Uri.parse(f.ref), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()

/** Streams the picked video straight from storage into the upload. */
actual fun videoAttachment(f: PickedFile): VideoAttachment {
    // A queued file may have gone away since the composer first checked it.
    check(canReadAttachment(f, video = true)) { uiText.attachmentUnavailable }
    val ctx = AppContext.context
    val uri = Uri.parse(f.ref)
    val type = ctx.contentResolver.getType(uri) ?: "video/mp4"
    // Some providers return zero for an unknown length even when bytes are readable.
    val size = pickedSize(f)?.takeIf { it > 0L } ?: -1L
    val body = object : RequestBody() {
        override fun contentType() = type.toMediaTypeOrNull()
        override fun contentLength() = size
        override fun writeTo(sink: BufferedSink) {
            ctx.contentResolver.openInputStream(uri)!!.source().use { sink.writeAll(it) }
        }
    }
    return VideoAttachment(app.marumaru.net.RequestBody(type, native = body), fileName(f) ?: "video.mp4", size.takeIf { it >= 0 })
}

actual fun canReadAttachment(f: PickedFile, video: Boolean): Boolean = runCatching {
    AppContext.context.contentResolver.openInputStream(Uri.parse(f.ref))?.use { it.read() >= 0 } == true
}.getOrDefault(false)

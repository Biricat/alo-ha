package app.marumaru

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun picked(uri: Uri): PickedFile {
    val r = AppContext.context.contentResolver
    val name = r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    val size = r.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }?.takeIf { it >= 0 }
    return PickedFile(name, r.getType(uri) ?: "application/octet-stream", size, uri) { r.openInputStream(uri)!!.toByteReadChannel() }
}

@Composable
actual fun rememberPicker(kind: PickKind, max: Int, onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val request = PickVisualMediaRequest(if (kind == PickKind.Images) ActivityResultContracts.PickVisualMedia.ImageOnly else ActivityResultContracts.PickVisualMedia.VideoOnly)
    if (kind == PickKind.Images && max > 1) {
        val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max)) { uris -> onPicked(uris.map(::picked)) }
        return { many.launch(request) }
    }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> onPicked(listOfNotNull(uri).map(::picked)) }
    return { one.launch(request) }
}

actual suspend fun prepareImage(f: PickedFile, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
    val uri = f.preview as Uri
    val r = AppContext.context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    r.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    val bitmap = r.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: error("unsupported image")
    var quality = 90
    while (true) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (out.size() <= maxBytes || quality <= 40) return@withContext out.toByteArray()
        quality -= 10
    }
    @Suppress("UNREACHABLE_CODE") ByteArray(0)
}

@androidx.compose.runtime.Composable
actual fun androidx.compose.ui.Modifier.dropFiles(onFiles: (List<PickedFile>) -> Unit): androidx.compose.ui.Modifier = this

package app.marumaru

import androidx.compose.ui.Modifier

import androidx.compose.runtime.Composable

/** A photo or video picked from the device; read only when it's used (videos stream straight into the upload). */
class PickedFile(
    val name: String?,
    val type: String,
    val size: Long?,
    /** What the picture loader shows as its preview (a content URI, a file path). */
    val preview: Any,
    val open: () -> io.ktor.utils.io.ByteReadChannel,
)

enum class PickKind { Images, Video }

/** The system's photo picker: up to [max] pictures, or one video. Returns the function that opens it. */
@Composable
expect fun rememberPicker(kind: PickKind, max: Int, onPicked: (List<PickedFile>) -> Unit): () -> Unit

/** Files dragged onto this from the computer's file manager (desktop); phones have no drag and drop between apps here. */
@Composable
expect fun Modifier.dropFiles(onFiles: (List<PickedFile>) -> Unit): Modifier

/**
 * A picked photo re-encoded as JPEG under [maxBytes] (Bluesky's limit is about 1 MB), its long edge at most 2048 px.
 * Re-encoding also drops the photo's metadata, location included.
 */
expect suspend fun prepareImage(f: PickedFile, maxBytes: Int = 950_000): ByteArray

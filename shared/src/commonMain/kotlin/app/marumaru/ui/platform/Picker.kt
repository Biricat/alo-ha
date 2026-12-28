package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import app.marumaru.features.VideoAttachment

/** A photo or video the person picked: its address on the device (a content:// link on Android, a file path on iOS). */
class PickedFile(val ref: String, internal val discardCopy: () -> Unit = {})

/** Only reject fresh picker results. Never delete existing draft files or provider originals. */
internal fun List<PickedFile>.withinLimit(room: Int): List<PickedFile> {
    drop(room).forEach { it.discardCopy() }
    return take(room)
}

enum class PickKind { Image, Images, Video }

/**
 * The system picker. [max] above 1 lets [PickKind.Images] pick several.
 * [importing] receives a cancel action while files are being copied, then null.
 */
@Composable
expect fun rememberPicker(
    kind: PickKind,
    max: Int = 1,
    importing: ((() -> Unit)?) -> Unit = {},
    onFailure: () -> Unit = {},
    onPicked: (List<PickedFile>) -> Unit,
): () -> Unit

/**
 * Re-encodes a picked photo as JPEG under [maxBytes] (Bluesky's blob limit is about 1 MB),
 * scaling the long edge to at most 2048 px. Also strips EXIF, including location. Blocking.
 */
expect fun prepareImage(f: PickedFile, maxBytes: Int = 950_000): ByteArray

/** A picked video for upload (streamed from storage where the platform can). */
expect fun videoAttachment(f: PickedFile): VideoAttachment

/** The picked file's name, when the system says. */
expect fun fileName(f: PickedFile): String?

expect fun canReadAttachment(f: PickedFile, video: Boolean): Boolean

/** A buffered upload needs a positive, representable ByteArray length. Streams need no such bound. */
internal fun bufferedVideoSize(bytes: Long?): Int? =
    bytes?.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()

/** Keep the provider's movie format. An unknown file must not be advertised as MPEG-4. */
internal fun videoContentType(name: String, lookup: (String) -> String?): String {
    val extension = name.substringAfterLast('.', "").lowercase()
    return when (extension) {
        "mov", "qt" -> "video/quicktime"
        "mp4" -> "video/mp4"
        "" -> "application/octet-stream"
        else -> lookup(extension)?.takeIf { it.startsWith("video/") } ?: "application/octet-stream"
    }
}

/** The original size when the picker exposes it, without loading the file. */
expect fun pickedSize(f: PickedFile): Long?

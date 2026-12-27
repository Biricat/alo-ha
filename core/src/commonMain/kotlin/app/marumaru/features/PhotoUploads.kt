package app.marumaru.features

import app.marumaru.i18n.uiText
import app.marumaru.model.Account
import app.marumaru.platform.sha256
import app.marumaru.platform.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement

/** In-memory receipts for one open composer. Never persist tokens, upload IDs or image bytes. */
class PhotoUploads {
    data class Progress(val handle: String, val index: Int, val total: Int, val stopping: Boolean = false)

    private data class Receipt(val session: String, val content: String, val alt: String, val value: JsonElement)
    private val receipts = mutableMapOf<Pair<String, Int>, Receipt>()
    private val state = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = state
    private var cancelled = false

    /** Start another attempt without discarding completed uploads. */
    fun restart() = synchronized(this) {
        cancelled = false
        state.value = null
    }

    /** An in-flight file may finish. The post itself must never start after cancellation. */
    fun cancel() = synchronized(this) {
        state.value?.let {
            cancelled = true
            state.value = it.copy(stopping = true)
        }
    }

    /** The account went away. Also stop work that has not reached the first file yet. */
    fun abandon() = synchronized(this) { cancelled = true }

    fun checkActive() = synchronized(this) {
        if (cancelled) throw UploadStopped()
    }

    /** The caller publishes only after this returns. Cancel and commit are mutually exclusive. */
    internal fun prepare(a: Account, images: List<ImageAttachment>, upload: (ImageAttachment) -> JsonElement): List<JsonElement> {
        checkActive()
        if (images.isEmpty()) return emptyList()
        val session = sha256(a.token.encodeToByteArray()).toHexString()
        val files = images.mapIndexed { index, image ->
            synchronized(this) {
                if (cancelled) throw UploadStopped()
                state.value = Progress(a.handle, index + 1, images.size)
            }
            val key = a.key to index
            val digest = sha256(image.bytes).toHexString()
            val saved = receipts[key]
            if (saved != null && saved.session == session && saved.content == digest && saved.alt == image.alt) {
                saved.value
            } else {
                checkActive()
                upload(image).also { receipts[key] = Receipt(session, digest, image.alt, it) }
            }
        }
        synchronized(this) {
            if (cancelled) throw UploadStopped()
            state.value = null
        }
        return files
    }

    fun finish() = synchronized(this) { state.value = null }
    fun forget(account: Account) { receipts.keys.removeAll { it.first == account.key } }
}

class UploadStopped : IllegalStateException(uiText.uploadStopped)

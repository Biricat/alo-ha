package app.marumaru

import android.graphics.BitmapFactory
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/**
 * Picture descriptions by Gemini Nano on the phone (ML Kit GenAI, through AICore), where the phone has it. It writes
 * English only; other languages are translated on the phone with Bergamot.
 */
object GeminiNano {
    private val describer: ImageDescriber by lazy { ImageDescription.getClient(ImageDescriberOptions.builder(AppContext.context).build()) }

    /** Read once at launch; the model downloads in the background where it can. */
    @Volatile var available = false
        private set

    fun check() = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        val status = runCatching { runInterruptible { describer.checkFeatureStatus().get() } }.getOrDefault(FeatureStatus.UNAVAILABLE)
        available = status == FeatureStatus.AVAILABLE
        if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) runCatching {
            describer.downloadFeature(object : com.google.mlkit.genai.common.DownloadCallback {
                override fun onDownloadStarted(bytesToDownload: Long) {}
                override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                override fun onDownloadFailed(e: com.google.mlkit.genai.common.GenAiException) {}
                override fun onDownloadCompleted() { available = true }
            })
        }
    }

    suspend fun describe(jpeg: ByteArray, language: String): String? {
        if (!available) return null
        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
        val english = runCatching { runInterruptible { describer.runInference(ImageDescriptionRequest.builder(bitmap).build()).get().description } }
            .getOrNull()?.trim()?.ifBlank { null } ?: return null
        val to = Lang.base(language)
        if (to == "en" || !Bergamot.supports(to)) return english
        return runCatching { Bergamot.prepare("en", to); Bergamot.translate(listOf(english), "en", to).single() }.getOrDefault(english)
    }
}


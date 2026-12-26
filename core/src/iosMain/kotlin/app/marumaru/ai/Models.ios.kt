package app.marumaru.ai

/** The device's models, implemented in Swift in `iosApp` (MediaPipe's sentence encoder, TensorFlow Lite). */
interface ModelEngine {
    fun embed(text: String): FloatArray?
    suspend fun picture(url: String, priority: Int, nudity: Boolean, labels: Boolean): Classify.Picture?
    fun heads(): String
}

actual object Models {
    @kotlin.concurrent.Volatile private var engine: ModelEngine? = null

    /** Called once at app start; until then posts go unlabelled. */
    fun install(e: ModelEngine) { engine = e }

    actual fun embed(text: String): FloatArray? = engine?.embed(text)
    actual suspend fun picture(url: String, priority: Int, nudity: Boolean, labels: Boolean): Classify.Picture? = engine?.picture(url, priority, nudity, labels)
    actual fun heads(): String = engine?.heads() ?: error("No models installed.")
}

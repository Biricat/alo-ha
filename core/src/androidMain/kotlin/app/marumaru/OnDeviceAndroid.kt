package app.marumaru

actual object OnDevice {
    actual fun detectLanguage(text: String): Pair<String, Float>? = FastText.detect(text)
    actual val translationLanguages: Set<String> get() = Bergamot.languages
    actual fun canTranslate(code: String): Boolean = Bergamot.supports(code)
    actual suspend fun prepareTranslation(from: String, to: String) = Bergamot.prepare(from, to)
    actual suspend fun translate(texts: List<String>, from: String, to: String): List<String> = Bergamot.translate(texts, from, to)
    actual val describesImages: Boolean get() = GeminiNano.available
    actual suspend fun describeImage(jpeg: ByteArray, language: String): String? = GeminiNano.describe(jpeg, language)
}

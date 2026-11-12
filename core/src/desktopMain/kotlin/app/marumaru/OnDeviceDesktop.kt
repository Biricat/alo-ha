package app.marumaru

/** No on-device models on desktop yet: it never guesses languages, never translates and never describes pictures. */
actual object OnDevice {
    actual fun detectLanguage(text: String): Pair<String, Float>? = null
    actual val translationLanguages: Set<String> get() = emptySet()
    actual fun canTranslate(code: String): Boolean = false
    actual suspend fun prepareTranslation(from: String, to: String) {}
    actual suspend fun translate(texts: List<String>, from: String, to: String): List<String> = error("Translation isn't on desktop yet.")
    actual val describesImages: Boolean get() = false
    actual suspend fun describeImage(jpeg: ByteArray, language: String): String? = null
}

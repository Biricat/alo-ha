package app.marumaru

// shortcut: no on-device language identification or translation on iOS yet; stage 4 brings them.
actual object OnDevice {
    actual fun detectLanguage(text: String): Pair<String, Float>? = null
    actual val translationLanguages: Set<String> = emptySet()
    actual fun canTranslate(code: String): Boolean = false
    actual suspend fun prepareTranslation(from: String, to: String) {}
    actual suspend fun translate(texts: List<String>, from: String, to: String): List<String> = error("Translation isn't on iOS yet.")
}

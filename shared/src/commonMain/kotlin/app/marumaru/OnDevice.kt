package app.marumaru

/**
 * What runs on the device without the network: language identification (fastText) and translation (Mozilla's
 * Bergamot) on Android. iOS has neither yet, so it never guesses and never translates.
 */
expect object OnDevice {
    /** (language code, probability) for [text], or null when it can't tell. */
    fun detectLanguage(text: String): Pair<String, Float>?
    val translationLanguages: Set<String>
    fun canTranslate(code: String): Boolean
    suspend fun prepareTranslation(from: String, to: String)
    suspend fun translate(texts: List<String>, from: String, to: String): List<String>
}

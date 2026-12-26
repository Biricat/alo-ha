package app.marumaru.platform

/**
 * What runs on the device without the network: language identification and translation (fastText and Mozilla's
 * Bergamot on Android; NaturalLanguage and Apple's Translation framework on iPhone).
 */
expect object OnDevice {
    /** Readies the models (Android copies fastText's out of the app once). */
    fun init()
    /** (language code, probability) for [text], or null when it can't tell. */
    fun detectLanguage(text: String): Pair<String, Float>?
    val translationLanguages: Set<String>
    fun canTranslate(code: String): Boolean
    suspend fun prepareTranslation(from: String, to: String)
    suspend fun translate(texts: List<String>, from: String, to: String): List<String>
}

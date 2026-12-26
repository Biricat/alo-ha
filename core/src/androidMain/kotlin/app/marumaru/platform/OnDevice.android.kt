package app.marumaru.platform

import app.marumaru.Bergamot
import app.marumaru.FastText

actual object OnDevice {
    actual fun init() {
        FastText.init(AppContext.context)
        Bergamot.init(AppContext.context)
    }
    actual fun detectLanguage(text: String): Pair<String, Float>? = FastText.detect(text)
    actual val translationLanguages: Set<String> get() = Bergamot.languages
    actual fun canTranslate(code: String): Boolean = Bergamot.supports(code)
    actual suspend fun prepareTranslation(from: String, to: String) = Bergamot.prepare(from, to)
    actual suspend fun translate(texts: List<String>, from: String, to: String): List<String> = Bergamot.translate(texts, from, to)
}

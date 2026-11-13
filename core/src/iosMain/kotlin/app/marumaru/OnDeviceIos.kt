package app.marumaru

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.create
import kotlin.coroutines.resume

/** A language guess from Apple's NaturalLanguage. */
class LanguageGuess(val code: String, val confidence: Float)

/**
 * Apple's on-device models, implemented in Swift in `iosApp` (FoundationModels, NaturalLanguage) and installed with
 * [OnDevice.install] at app start. The notification extension installs none.
 */
interface AppleIntelligence {
    /** FoundationModels can describe pictures here: iOS 27, an Apple Intelligence iPhone, turned on, model ready. */
    fun describesImages(): Boolean

    /** Alt text for [jpeg] in [language]; [done] gets null when it couldn't. */
    fun describeImage(jpeg: NSData, language: String, done: (String?) -> Unit)

    /** The language of [text] (NLLanguageRecognizer), or null when it can't tell. */
    fun detectLanguage(text: String): LanguageGuess?

    /** The languages Apple's Translation framework supports (base codes like "de"); [done] once known. */
    fun translationLanguages(done: (List<String>) -> Unit)

    /** [texts] translated on the device when the [from]→[to] pair is installed (iOS 26); [done] gets null otherwise. */
    fun translate(texts: List<String>, from: String, to: String, done: (List<String>?) -> Unit)

    /** FoundationModels can answer text prompts: iOS 26 or later, an Apple Intelligence iPhone, turned on, model ready. */
    fun writesText(): Boolean

    /** The model's answer to [prompt] after [instructions]; [done] gets null when it couldn't. */
    fun answer(instructions: String, prompt: String, maxTokens: Int, done: (String?) -> Unit)
}

/** Apple Intelligence's language model as one of [Understand]'s models. */
class AppleIntelligenceText(private val bridge: AppleIntelligence) : Understand.Model {
    override val name get() = "Apple Intelligence"
    override fun ready() = runCatching { bridge.writesText() }.getOrDefault(false)
    override suspend fun answer(instructions: String, prompt: String, maxWords: Int): String? =
        suspendCancellableCoroutine { c -> bridge.answer(instructions, prompt, maxWords * 2) { c.resume(it) } }
}

actual object OnDevice {
    @kotlin.concurrent.Volatile private var apple: AppleIntelligence? = null

    /** Called once at app start with the Swift implementation. */
    fun install(bridge: AppleIntelligence) {
        apple = bridge
        describes = runCatching { bridge.describesImages() }.getOrDefault(false)
        Understand.install(AppleIntelligenceText(bridge))
        runCatching { bridge.translationLanguages { languages = it.toSet() } }
    }

    @kotlin.concurrent.Volatile private var describes = false

    actual fun detectLanguage(text: String): Pair<String, Float>? = apple?.detectLanguage(text)?.let { it.code to it.confidence }

    @kotlin.concurrent.Volatile private var languages: Set<String> = emptySet()

    /** Apple's Translation framework, on the device; pairs are downloaded in the system's settings (Translate). */
    actual val translationLanguages: Set<String> get() = languages
    actual fun canTranslate(code: String): Boolean = Lang.base(code) in languages
    actual suspend fun prepareTranslation(from: String, to: String) {}
    actual suspend fun translate(texts: List<String>, from: String, to: String): List<String> {
        val bridge = apple ?: error("Translation isn't available.")
        return suspendCancellableCoroutine { c -> bridge.translate(texts, Lang.base(from), Lang.base(to)) { c.resume(it) } }
            ?: error("Download ${languageName(from)} and ${languageName(to)} in Settings, Apps, Translate.")
    }

    actual val describesImages: Boolean get() = describes

    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    actual suspend fun describeImage(jpeg: ByteArray, language: String): String? {
        val bridge = apple ?: return null
        val data = jpeg.usePinned { NSData.create(bytes = it.addressOf(0), length = jpeg.size.toULong()) }
        return suspendCancellableCoroutine { c -> bridge.describeImage(data, language) { c.resume(it) } }
    }
}

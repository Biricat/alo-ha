package app.marumaru

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** llama.cpp on iPhone, implemented in Swift (iosApp/MaruMaru/LlamaBridge.swift) over llama.xcframework. */
interface LlamaBridge {
    /** Loads the model at [path] (replacing any loaded one); false when it couldn't. */
    fun load(path: String, threads: Int, nCtx: Int): Boolean

    /** The answer to [system] + [user] in the model's chat format, starting with [prefill]; [done] gets null when it couldn't. */
    fun answer(system: String, user: String, prefill: String, maxTokens: Int, done: (String?) -> Unit)

    /** Downloads [url] to [path], checking its SHA-256 as it streams; [done] gets an error message, or null on success. */
    fun download(url: String, path: String, sha256: String, progress: (Float) -> Unit, done: (String?) -> Unit)
}

/** An open model ([OpenModels]) answering through llama.cpp on iPhone. */
object IosLlama : Understand.Model {
    @kotlin.concurrent.Volatile private var bridge: LlamaBridge? = null
    private val lock = Mutex()
    private var loaded: String? = null

    /** Called once at app start with the Swift implementation. */
    fun install(b: LlamaBridge) { bridge = b; Understand.install(this) }

    override val name get() = OpenModels.chosen.name
    override fun ready() = bridge != null && OpenModels.downloaded(OpenModels.chosen)

    override suspend fun answer(instructions: String, prompt: String, maxWords: Int): String? {
        val b = bridge ?: return null
        val e = OpenModels.chosen
        return lock.withLock {
            if (loaded != e.path) loaded = e.path.takeIf { b.load(e.path, 4, 1024) }
            if (loaded == null) return@withLock null
            suspendCancellableCoroutine<String?> { c -> b.answer(instructions, prompt, e.prefill, maxWords * 2) { c.resume(it) } }
                ?.let(OpenModels::answerOnly)?.ifBlank { null }
        }
    }

    suspend fun download(e: OpenModels.Entry, progress: (Float) -> Unit) {
        val b = bridge ?: error("Open models aren't on this iPhone.")
        suspendCancellableCoroutine<Unit> { c ->
            b.download(e.url, e.path, e.sha256, progress) { err -> if (err == null) c.resume(Unit) else c.resumeWithException(IllegalStateException(err)) }
        }
    }
}

actual fun openModelsRun() = true

actual suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit) = IosLlama.download(e, progress)

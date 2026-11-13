package app.marumaru

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** llama.cpp on iPhone, implemented in Swift (iosApp/MaruMaru/LlamaBridge.swift) over llama.xcframework. */
interface LlamaBridge {
    /** Loads the embedding model at [path] (replacing any loaded one); false when it couldn't. */
    fun load(path: String, threads: Int, nCtx: Int, nSeq: Int): Boolean

    /** Unit-length vectors for [texts], end to end in one list; [done] gets null when it couldn't. */
    fun embed(texts: List<String>, done: (List<Float>?) -> Unit)

    /** Downloads [url] to [path], checking its SHA-256 as it streams; [done] gets an error message, or null on success. */
    fun download(url: String, path: String, sha256: String, progress: (Float) -> Unit, done: (String?) -> Unit)
}

/** The embedding model ([OpenModels]) through llama.cpp on iPhone. */
object IosLlama : Understand.Embedder {
    @kotlin.concurrent.Volatile private var bridge: LlamaBridge? = null
    private val lock = Mutex()
    private var loaded: String? = null
    private const val BATCH = 8

    /** Called once at app start with the Swift implementation. */
    fun install(b: LlamaBridge) { bridge = b; Understand.install(this) }

    override val name get() = OpenModels.chosen.name
    override fun ready() = bridge != null && OpenModels.downloaded(OpenModels.chosen)

    override suspend fun embed(texts: List<String>, query: Boolean): List<FloatArray>? {
        val b = bridge ?: return null
        val e = OpenModels.chosen
        return lock.withLock {
            if (loaded != e.path) loaded = e.path.takeIf { b.load(e.path, 2, 512, BATCH) }
            if (loaded == null) return@withLock null
            val prefix = if (query) e.queryPrefix else e.docPrefix
            texts.chunked(BATCH).flatMap { chunk ->
                val flat = suspendCancellableCoroutine<List<Float>?> { c -> b.embed(chunk.map { prefix + it }) { c.resume(it) } } ?: return@withLock null
                val n = flat.size / chunk.size
                chunk.indices.map { i -> FloatArray(n) { flat[i * n + it] } }
            }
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

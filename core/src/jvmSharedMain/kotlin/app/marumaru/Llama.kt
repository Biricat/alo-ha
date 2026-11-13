package app.marumaru

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** llama.cpp through native/llama/jni.cpp (built by native/llama/build.sh). */
object LlamaNative {
    external fun loadEmbedder(path: String, threads: Int, nCtx: Int, nSeq: Int): Long
    external fun free(handle: Long)
    /** Unit-length vectors for [texts], end to end in one array (n_embd floats each); null when it couldn't. */
    external fun embed(handle: Long, texts: Array<String>): FloatArray?

    /** Loaded once: from the APK on Android; on the computer, copied out of the app's resources first. */
    val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("marumaru_llama") }.isSuccess || runCatching {
            val os = System.getProperty("os.name").lowercase().let { if ("mac" in it) "darwin" else if ("win" in it) "windows" else "linux" }
            val arch = System.getProperty("os.arch").let { if (it == "aarch64") "arm64" else if (it == "amd64") "x86_64" else it }
            val name = System.mapLibraryName("marumaru_llama")
            val res = LlamaNative::class.java.getResourceAsStream("/natives/$os-$arch/$name") ?: error("no llama.cpp for $os-$arch")
            val out = File(cacheDir(), name)
            res.use { i -> out.outputStream().use { i.copyTo(it) } }
            System.load(out.path)
        }.isSuccess
    }
}

/** An embedding model ([OpenModels]) through llama.cpp, once downloaded. */
object LlamaEmbedder : Understand.Embedder {
    // Two threads at background priority (set in jni.cpp): this is background work and the screen comes first.
    private const val THREADS = 2
    /**
     * Posts read in one pass, and the room they share: 64 tokens a post, plenty for what a post means. Measured: the
     * context's size costs time on every pass (2048 took several times longer than 512 for the same posts).
     */
    private const val BATCH = 8
    private const val CONTEXT = 512
    private val lock = Mutex()
    private var handle = 0L
    private var file: String? = null

    override val name get() = OpenModels.chosen.name
    override fun ready() = LlamaNative.loaded && OpenModels.downloaded(OpenModels.chosen)

    override suspend fun embed(texts: List<String>, query: Boolean): List<FloatArray>? = withContext(Dispatchers.IO) {
        val e = OpenModels.chosen
        lock.withLock {
            if (file != e.path) {
                if (handle != 0L) LlamaNative.free(handle)
                handle = LlamaNative.loadEmbedder(e.path, THREADS, CONTEXT, BATCH)
                file = e.path.takeIf { handle != 0L }
            }
            if (handle == 0L) return@withLock null
            val prefix = if (query) e.queryPrefix else e.docPrefix
            texts.chunked(BATCH).flatMap { chunk ->
                val flat = LlamaNative.embed(handle, chunk.map { prefix + it }.toTypedArray()) ?: return@withLock null
                val n = flat.size / chunk.size
                chunk.indices.map { i -> flat.copyOfRange(i * n, (i + 1) * n) }
            }
        }
    }

    /** Downloads [e] (checked against its SHA-256); [progress] gets 0..1. */
    suspend fun download(e: OpenModels.Entry, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val f = File(e.path)
        if (f.exists()) return@withContext
        f.parentFile.mkdirs()
        val tmp = File(e.path + ".part")
        val sha = MessageDigest.getInstance("SHA-256")
        okhttp3.OkHttpClient().newCall(okhttp3.Request.Builder().url(e.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpError(r.code, "", "HTTP ${r.code}")
            r.body.byteStream().use { i ->
                tmp.outputStream().use { o ->
                    val buf = ByteArray(256 * 1024)
                    var done = 0L
                    while (true) {
                        val n = i.read(buf); if (n < 0) break
                        sha.update(buf, 0, n); o.write(buf, 0, n); done += n
                        progress(done.toFloat() / e.bytes)
                    }
                }
            }
        }
        if (sha.digest().joinToString("") { "%02x".format(it) } != e.sha256) { tmp.delete(); error("Download was damaged.") }
        check(tmp.renameTo(f)) { "Couldn't keep the model." }
    }
}

actual fun openModelsRun() = LlamaNative.loaded

actual suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit) = LlamaEmbedder.download(e, progress)

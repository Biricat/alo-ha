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
    external fun load(path: String, threads: Int, nCtx: Int): Long
    external fun free(handle: Long)
    external fun answer(handle: Long, system: String, user: String, prefill: String, grammar: String, maxTokens: Int): String?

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

/** An open model ([OpenModels]) answering through llama.cpp, once downloaded. */
object LlamaModel : Understand.Model {
    private val lock = Mutex()
    private var handle = 0L
    private var file: String? = null

    override val name get() = OpenModels.chosen.name
    override fun ready() = LlamaNative.loaded && OpenModels.downloaded(OpenModels.chosen)

    override suspend fun answer(instructions: String, prompt: String, maxWords: Int): String? = withContext(Dispatchers.IO) {
        val e = OpenModels.chosen
        lock.withLock {
            if (file != e.path) {
                if (handle != 0L) LlamaNative.free(handle)
                // Leave cores for the app itself; one post's prompt and answer fit in 1024 tokens, which keeps memory down.
                handle = LlamaNative.load(e.path, (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 4), 1024)
                file = e.path.takeIf { handle != 0L }
            }
            if (handle == 0L) return@withLock null
            LlamaNative.answer(handle, instructions, prompt, e.prefill, "", maxWords * 2)?.let(OpenModels::answerOnly)?.ifBlank { null }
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

actual suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit) = LlamaModel.download(e, progress)

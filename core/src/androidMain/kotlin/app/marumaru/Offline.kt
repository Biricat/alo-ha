package app.marumaru

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** Loads a library built by native/bergamot/build.sh; false when this phone's ABI has none. */
private fun loads(lib: String) = runCatching { System.loadLibrary(lib) }
    .onFailure { android.util.Log.w("Hiroba", "No $lib", it) }.isSuccess

/** Language identification with fastText's lid.176 model (CC-BY-SA 3.0), bundled in the app. */
object FastText {
    @JvmStatic private external fun load(path: String)
    @JvmStatic private external fun identify(text: String): String

    @Volatile private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Null until [init] has run and the model was loaded (or failed to). */
    @Volatile private var ready: Boolean? = null

    @Synchronized private fun ready(): Boolean = ready ?: run {
        val c = app ?: return false
        // fastText reads its model from a file, so the bundled one is copied out once.
        (loads("marumaru_lid") && runCatching {
            val f = File(c.noBackupFilesDir, "lid.176.ftz")
            if (!f.exists()) c.assets.open("lid.176.ftz").use { i -> File(c.noBackupFilesDir, "lid.tmp").also { t -> t.outputStream().use { i.copyTo(it) }; t.renameTo(f) } }
            load(f.path)
        }.onFailure { android.util.Log.w("Hiroba", "fastText model failed", it) }.isSuccess).also { ready = it }
    }

    private val punctuation = Regex("""[^\p{L}\p{M}\p{N}\s]+""")

    /** (ISO 639 code, probability), or null when it can't run. */
    fun detect(text: String): Pair<String, Float>? {
        if (!ready()) return null
        // fastText splits on spaces only, so "Morgen," is an unknown word; lowercase words alone guess far better.
        val r = identify(text.lowercase().replace(punctuation, " ")).split(' ')
        return if (r.size == 2) r[0] to (r[1].toFloatOrNull() ?: 0f) else null
    }
}

/**
 * Translation with Mozilla's Bergamot engine and Firefox's translation models (MPL-2.0), on the device. Models are
 * per language pair to or from English; other pairs go through English. They download from Mozilla's model server
 * the first time a pair is needed, about 20–40 MB each.
 */
object Bergamot {
    @JvmStatic private external fun load(config: String, model: String, lex: String, srcVocab: String, trgVocab: String): Long
    @JvmStatic private external fun free(model: Long)
    @JvmStatic private external fun translate(model: Long, second: Long, texts: Array<String>): Array<String>

    /** Languages Firefox has models for, to and from English. */
    val languages = setOf(
        "af", "ar", "az", "be", "bg", "bn", "bs", "ca", "cs", "da", "de", "el", "en", "es", "et", "eu", "fa", "fi", "fr",
        "gl", "gu", "he", "hi", "hr", "hu", "id", "is", "it", "ja", "kn", "ko", "lt", "lv", "ml", "mr", "ms", "nb", "nl",
        "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sr", "sv", "ta", "te", "th", "tl", "tr", "uk", "ur", "vi", "zh",
    )

    /** Our code for a language as Firefox names its models. */
    private fun model(code: String) = when (val b = code.substringBefore('-').lowercase()) {
        "zh" -> if (code.contains("Hant", true) || code.endsWith("TW", true) || code.endsWith("HK", true)) "zh-Hant" else "zh-Hans"
        "no", "nn" -> "nb"
        "fil" -> "tl"
        "iw" -> "he"
        "in" -> "id"
        else -> b
    }

    /** 64-bit phones only: Bergamot's ARM code is AArch64-only. */
    private val native by lazy { loads("marumaru_bergamot") }

    fun supports(code: String) = native && model(code).substringBefore('-').let { it in languages || it == "zh" }

    private const val SERVER = "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records"
    private const val FILES = "https://firefox-settings-attachments.cdn.mozilla.net/"

    @Volatile private var dir: File? = null
    fun init(ctx: Context) { if (dir == null) dir = File(ctx.applicationContext.noBackupFilesDir, "translations") }

    private class Attachment(val name: String, val type: String, val hash: String, val location: String, val version: String)

    /** Newest released model files per "from>to", from Mozilla's catalogue (read once per run). */
    private val catalogue = Mutex()
    @Volatile private var files: Map<String, List<Attachment>>? = null

    private suspend fun filesFor(pair: String): List<Attachment> = catalogue.withLock {
        files ?: run {
            val records = get(SERVER).jsonObject["data"]!!.jsonArray.map { it.jsonObject }
            records.filter { r ->
                // Released models only (no alpha versions), as Firefox for Android on its release channel gets them:
                // some pairs (Japanese to English) exist only as Android builds.
                val v = r["version"]?.jsonPrimitive?.content.orEmpty()
                v.matches(Regex("""\d+(\.\d+)*""")) && forAndroid(r["filter_expression"]?.jsonPrimitive?.content)
            }.groupBy { "${it["fromLang"]!!.jsonPrimitive.content}>${it["toLang"]!!.jsonPrimitive.content}" }.mapValues { (_, rs) ->
                val newest = rs.maxOf { version(it["version"]!!.jsonPrimitive.content) }
                rs.filter { version(it["version"]!!.jsonPrimitive.content) == newest }.map { r ->
                    val a = r["attachment"]!!.jsonObject
                    Attachment(r["name"]!!.jsonPrimitive.content, r["fileType"]!!.jsonPrimitive.content, a["hash"]!!.jsonPrimitive.content, a["location"]!!.jsonPrimitive.content, r["version"]!!.jsonPrimitive.content)
                }
            }.also { files = it }
        }
    }[pair] ?: error("Can't translate this language yet.")

    /**
     * Whether a Remote Settings filter expression holds for Firefox for Android, release channel. They're plain
     * comparisons joined by || and && (`env.appinfo.OS == 'Android'`, `env.channel != 'release'`); anything else is skipped.
     */
    fun forAndroid(expression: String?): Boolean {
        if (expression.isNullOrBlank()) return true
        val env = mapOf("env.appinfo.OS" to "Android", "env.channel" to "release")
        val test = Regex("""^\s*([\w.]+)\s*(==|!=)\s*'([^']*)'\s*$""")
        return expression.split("||").any { all ->
            all.split("&&").all { part ->
                val m = test.find(part) ?: return false
                val (key, op, value) = m.destructured
                val actual = env[key] ?: return false
                (actual == value) == (op == "==")
            }
        }
    }

    private fun version(v: String) = v.split('.').map { it.toInt() }.let { (it + listOf(0, 0, 0)).take(3) }.let { it[0] * 1_000_000 + it[1] * 1_000 + it[2] }

    /** Downloads [a] into [into], checking its SHA-256 against the catalogue. */
    private fun download(a: Attachment, into: File): File {
        val f = File(into, a.name)
        if (f.exists()) return f
        into.mkdirs()
        val tmp = File(into, a.name + ".part")
        val sha = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(FILES + a.location).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpError(r.code, "", "HTTP ${r.code}")
            r.body.byteStream().use { i ->
                tmp.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val n = i.read(buf); if (n < 0) break; sha.update(buf, 0, n); o.write(buf, 0, n) }
                }
            }
        }
        val got = sha.digest().joinToString("") { "%02x".format(it) }
        if (got != a.hash) { tmp.delete(); error("Download was damaged.") }
        tmp.renameTo(f)
        return f
    }

    private class Files(val model: File, val lex: File, val src: File, val trg: File)

    /** One download per pair at a time, so two callers never write the same file. */
    private val fetching = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /** [pair]'s model files, downloaded the first time (and older versions of it removed). */
    private suspend fun filesOf(pair: String): Files = fetching.getOrPut(pair) { Mutex() }.withLock {
        val d = dir ?: error("Translation isn't ready.")
        val files = filesFor(pair)
        // One folder per model version, so a newer model never mixes with an older one's files.
        val into = File(d, "$pair/${files.first().version}")
        // Earlier versions (and 0.2.6's unversioned files) of this pair: tens of megabytes no longer used.
        File(d, pair).listFiles()?.filter { it.name != into.name }?.forEach { it.deleteRecursively() }
        val fs = files.associate { it.type to download(it, into) }
        Files(fs.getValue("model"), fs.getValue("lex"), fs["vocab"] ?: fs.getValue("srcvocab"), fs["vocab"] ?: fs.getValue("trgvocab"))
    }

    /** The one or two pairs from [from] to [to] (through English when neither is English). */
    private fun pairs(from: String, to: String): List<String> {
        val f = model(from); val t = model(to)
        return if (f == "en" || t == "en") listOf("$f>$t") else listOf("$f>en", "en>$t")
    }

    /** Bergamot's service isn't thread-safe: one load or translation at a time, and models are only freed under it too. */
    private val engine = Mutex()
    /** Loaded models by pair, least recently used first. Each takes tens of megabytes, so only [LOADED] stay. */
    private val models = LinkedHashMap<String, Long>(8, 0.75f, true)
    private const val LOADED = 3

    /** Frees every loaded model (nothing translated for a minute, or the system wants memory back); each loads again when next used. */
    fun release() {
        if (!engine.tryLock()) return
        try { models.values.forEach(::free); models.clear() } finally { engine.unlock() }
    }

    private var idle: kotlinx.coroutines.Job? = null
    private val idleScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** [pair]'s loaded model; call with [engine] held. Makes room by freeing the least used ones not in [needed]. */
    private fun loaded(pair: String, f: Files, needed: List<String>): Long = models[pair] ?: run {
        models.keys.filter { it !in needed }.take((models.size + 1 - LOADED).coerceAtLeast(0)).forEach { k -> models.remove(k)?.let(::free) }
        // Firefox's settings. The files go in as memory (see jni.cpp); marian still reads the vocab names from here.
        val config = """
            |vocabs:
            |  - ${f.src.path}
            |  - ${f.trg.path}
            |beam-size: 1
            |normalize: 1.0
            |word-penalty: 0
            |max-length-break: 128
            |mini-batch-words: 1024
            |workspace: 128
            |max-length-factor: 2.0
            |skip-cost: true
            |cpu-threads: 0
            |quiet: true
            |quiet-translation: true
            |gemm-precision: int8shiftAlphaAll
            |""".trimMargin()
        load(config, f.model.path, f.lex.path, f.src.path, f.trg.path).also { models[pair] = it }
    }

    /** Background downloads go one at a time, so a translation you asked for isn't stuck behind thirty of them. */
    private val background = kotlinx.coroutines.sync.Semaphore(1)

    /** Downloads the models for [from] → [to] ahead of time (not loaded until used). */
    suspend fun prepare(from: String, to: String) {
        withContext(Dispatchers.IO) { background.withPermit { pairs(from, to).forEach { filesOf(it) } } }
    }

    suspend fun translate(texts: List<String>, from: String, to: String): List<String> = withContext(backgroundWork) {
        if (texts.isEmpty()) return@withContext texts
        val ps = pairs(from, to)
        val fs = ps.map { filesOf(it) }
        engine.withLock {
            val handles = ps.zip(fs).map { (p, f) -> loaded(p, f, ps) }
            translate(handles[0], handles.getOrElse(1) { 0L }, texts.toTypedArray()).toList()
        }.also {
            idle?.cancel()
            idle = idleScope.launch { kotlinx.coroutines.delay(IDLE_MS); release() }
        }
    }

    private const val IDLE_MS = 60_000L
}

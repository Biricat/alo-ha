package app.marumaru

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** Loads a library built by native/bergamot/build.sh; false when this phone's ABI has none. */
private fun loads(lib: String) = runCatching { System.loadLibrary(lib) }
    .onFailure { android.util.Log.w("MaruMaru", "No $lib", it) }.isSuccess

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
        }.onFailure { android.util.Log.w("MaruMaru", "fastText model failed", it) }.isSuccess).also { ready = it }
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

    private class Attachment(val name: String, val type: String, val hash: String, val location: String)

    /** Newest released model files per "from>to", from Mozilla's catalogue (read once per run). */
    private val catalogue = Mutex()
    @Volatile private var files: Map<String, List<Attachment>>? = null

    private suspend fun filesFor(pair: String): List<Attachment> = catalogue.withLock {
        files ?: run {
            val records = get(SERVER).jsonObject["data"]!!.jsonArray.map { it.jsonObject }
            records.filter { r ->
                // Released models only; alpha versions and channel-gated ones are for Firefox Nightly.
                val v = r["version"]?.jsonPrimitive?.content.orEmpty()
                r["filter_expression"]?.jsonPrimitive?.content.isNullOrEmpty() && v.matches(Regex("""\d+(\.\d+)*"""))
            }.groupBy { "${it["fromLang"]!!.jsonPrimitive.content}>${it["toLang"]!!.jsonPrimitive.content}" }.mapValues { (_, rs) ->
                val newest = rs.maxOf { version(it["version"]!!.jsonPrimitive.content) }
                rs.filter { version(it["version"]!!.jsonPrimitive.content) == newest }.map { r ->
                    val a = r["attachment"]!!.jsonObject
                    Attachment(r["name"]!!.jsonPrimitive.content, r["fileType"]!!.jsonPrimitive.content, a["hash"]!!.jsonPrimitive.content, a["location"]!!.jsonPrimitive.content)
                }
            }.also { files = it }
        }
    }[pair] ?: error("Can't translate this language yet.")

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

    /** Loaded models by "from>to"; native handles live for the whole run. */
    private val models = HashMap<String, Long>()
    /** Bergamot's service isn't thread-safe: one load or translation at a time. */
    private val engine = Mutex()

    private suspend fun modelFor(from: String, to: String): Long {
        val pair = "$from>$to"
        engine.withLock { models[pair] }?.let { return it }
        val d = dir ?: error("Translation isn't ready.")
        val into = File(d, pair)
        val fs = filesFor(pair).associate { it.type to download(it, into) }
        val src = fs["vocab"] ?: fs.getValue("srcvocab")
        val trg = fs["vocab"] ?: fs.getValue("trgvocab")
        // Firefox's settings. The files go in as memory (see jni.cpp); marian still reads the vocab names from here.
        val config = """
            |vocabs:
            |  - ${src.path}
            |  - ${trg.path}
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
        return engine.withLock { models.getOrPut(pair) { load(config, fs.getValue("model").path, fs.getValue("lex").path, src.path, trg.path) } }
    }

    /** The one or two models from [from] to [to] (through English when neither is English). */
    private suspend fun route(from: String, to: String): Pair<Long, Long> {
        val f = model(from); val t = model(to)
        return when {
            f == "en" || t == "en" -> modelFor(f, t) to 0L
            else -> modelFor(f, "en") to modelFor("en", t)
        }
    }

    /** Makes sure the models for [from] → [to] are on the phone and loaded. */
    suspend fun prepare(from: String, to: String) { withContext(Dispatchers.IO) { route(from, to) } }

    suspend fun translate(texts: List<String>, from: String, to: String): List<String> = withContext(Dispatchers.IO) {
        if (texts.isEmpty()) return@withContext texts
        val (a, b) = route(from, to)
        engine.withLock { translate(a, b, texts.toTypedArray()).toList() }
    }
}

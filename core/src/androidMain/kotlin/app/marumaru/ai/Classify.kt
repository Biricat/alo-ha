package app.marumaru.ai

import kotlin.concurrent.Volatile
import app.marumaru.config.AppConfig
import app.marumaru.model.Post
import app.marumaru.model.Topics
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.post
import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

/**
 * What a post is about and how it comes across, worked out on the device; nothing is uploaded.
 *
 * - Text: the Universal Sentence Encoder (also used by For you) turns it into a vector. Topics are the nearest
 *   [Topics] by example sentences; emotion comes from a small layer trained on Google's GoEmotions dataset.
 * - Pictures: EfficientNet-Lite0 (Apache-2.0, ImageNet classes) names what's in them (those names also count toward
 *   topics), and an open MobileNet model (GantMan/nsfw_model, MIT) spots nudity.
 */
object Classify {
    @Serializable
    private data class Spec(
        val center: List<Float>,
        val topics: Map<String, List<Float>>,
        val emotion: Head,
    )

    @Serializable
    private data class Head(val names: List<String>, val w1: List<List<Float>>, val b1: List<Float>, val w2: List<List<Float>>, val b2: List<Float>)

    private lateinit var app: Context

    fun init(ctx: Context) {
        if (!::app.isInitialized) app = ctx.applicationContext
    }

    private val embedder by lazy {
        TextEmbedder.createFromOptions(
            app,
            TextEmbedder.TextEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("universal_sentence_encoder.tflite").build())
                .setL2Normalize(true)
                .build(),
        )
    }

    /** The sentence vector for [text] (100 numbers, unit length); one model shared with For you. */
    @Synchronized
    fun embed(text: String): FloatArray? = runCatching { embedder.embed(text).embeddingResult().embeddings()[0].floatEmbedding() }.getOrNull()

    private val spec by lazy { Json.decodeFromString<Spec>(app.assets.open("classifiers.json").bufferedReader().readText()) }

    data class Labels(val topics: Set<String>, val emotion: String?)

    /** Topics and emotion for [text], plus what's pictured in [pictured]. Too-short text says nothing. */
    fun text(text: String, pictured: List<String> = emptyList()): Labels {
        val words = text.split(Regex("\\s+")).count { w -> w.any { it.isLetter() } }
        val emotion = if (words >= 3) embed(text)?.let { emotionOf(it) } else null
        val about = (if (words >= 3) text else "") + if (pictured.isEmpty()) "" else "\nA photo of " + pictured.joinToString(", ")
        val topics = if (about.isBlank()) emptySet() else embed(about.take(600))?.let { topicsOf(it) }.orEmpty()
        return Labels(topics, emotion)
    }

    private fun topicsOf(v: FloatArray): Set<String> {
        val c = FloatArray(v.size) { v[it] - spec.center[it] }
        val n = sqrt(c.sumOf { (it * it).toDouble() }).toFloat().takeIf { it > 0 } ?: return emptySet()
        val scores = spec.topics.map { (id, p) -> id to p.indices.sumOf { (c[it] / n * p[it]).toDouble() } }.sortedByDescending { it.second }
        val best = scores.first().second
        // shortcut: fixed thresholds tuned on a handful of sample posts; per-topic calibration would be fairer.
        return scores.take(2).filter { it.second >= TOPIC_MIN && it.second >= best - 0.12 }.map { it.first }.toSet()
    }

    private fun emotionOf(v: FloatArray): String? {
        val h = spec.emotion
        val hidden = FloatArray(h.b1.size) { j -> maxOf(0f, h.b1[j] + v.indices.sumOf { (v[it] * h.w1[it][j]).toDouble() }.toFloat()) }
        val z = DoubleArray(h.b2.size) { k -> h.b2[k] + hidden.indices.sumOf { (hidden[it] * h.w2[it][k]).toDouble() } }
        val top = z.max()
        val p = z.map { exp(it - top) }.let { e -> e.map { it / e.sum() } }
        val best = p.indices.maxBy { p[it] }
        return h.names[best].takeIf { p[best] >= EMOTION_MIN && it != "neutral" }
    }

    // ---------- pictures ----------

    private fun mapped(asset: String) = app.assets.openFd(asset).let { fd ->
        FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
    }

    private val imagenet by lazy { app.assets.open("imagenet_labels.txt").bufferedReader().readLines() }

    private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

    /**
     * Thumbnails downloading at once, most urgent first: what's on screen or next (a low priority number) before
     * what's further down or in another tab. A plain queue let background work starve what you were about to see.
     */
    private val downloads = Ranked(AppConfig.PICTURE_DOWNLOADS)

    /** Like a semaphore, but whoever waits with the lowest priority gets in first (first come among equals). */
    private class Ranked(private var free: Int) {
        private val waiting = java.util.PriorityQueue<Pair<Long, kotlinx.coroutines.CompletableDeferred<Unit>>>(compareBy { it.first })
        private var seq = 0L

        suspend fun <T> run(priority: Int, block: suspend () -> T): T {
            val turn = synchronized(this) {
                if (free > 0) { free--; null }
                else kotlinx.coroutines.CompletableDeferred<Unit>().also { waiting += (priority.coerceAtLeast(0).toLong() * 1_000_000_000L + seq++) to it }
            }
            if (turn != null) try {
                turn.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Given up while waiting: leave the queue, or pass on the turn if it had just arrived.
                if (!synchronized(this) { waiting.removeIf { it.second === turn } }) release()
                throw e
            }
            try { return block() } finally { release() }
        }

        private fun release() = synchronized(this) { waiting.poll()?.second?.complete(Unit) ?: run { free++ } }
    }

    /** Pictures going through the models at once: one per processor core. */
    private val models = Semaphore(cores)

    /** Interpreters for one model, one per core at most: an interpreter can't be shared between threads, so each check borrows one. */
    private class Pool(asset: String) {
        private val model by lazy { mapped(asset) }
        private val free = java.util.concurrent.LinkedBlockingQueue<Interpreter>()
        private val made = java.util.concurrent.atomic.AtomicInteger(0)

        fun <T> use(block: (Interpreter) -> T): T {
            val i = free.poll() ?: if (made.incrementAndGet() <= cores) {
                try {
                    // XNNPACK hits SIGILL on the arm64 emulator (ranchu), so plain kernels there; and if a model won't
                    // load with XNNPACK on a phone, it gets plain kernels too.
                    runCatching { Interpreter(model, Interpreter.Options().setNumThreads(1).setUseXNNPACK(android.os.Build.HARDWARE != "ranchu")) }
                        .getOrElse { Interpreter(model, Interpreter.Options().setNumThreads(1).setUseXNNPACK(false)) }
                } catch (e: Throwable) {
                    // Give the slot back, or after a few failures every check would wait here forever (and with
                    // sensitive content off, posts with pictures would never show).
                    made.decrementAndGet()
                    throw e
                }
            } else {
                made.decrementAndGet()
                free.take()
            }
            try { return block(i) } finally { free.put(i) }
        }
    }

    private val nsfwPool = Pool("nsfw_mobilenet.tflite")
    private val labelPool = Pool("efficientnet_lite0.tflite")

    data class Picture(val labels: List<String>, val nudity: Boolean)

    /** What's in the picture at [url], from Coil's cache when the feed already loaded it. */
    suspend fun picture(url: String, priority: Int = 0): Picture? {
        val bmp = downloads.run(priority) {
            withTimeoutOrNull(AppConfig.PICTURE_TIMEOUT_MS) {
                val r = SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(url).size(320).allowHardware(false).build())
                r.image?.toBitmap()
            }
        } ?: return null
        return models.withPermit { withContext(Dispatchers.Default) {
            val labels = runCatching { labels(bmp) }.getOrDefault(emptyList())
            Picture(labels, runCatching { nudity(bmp) }.getOrDefault(false))
        } }
    }

    /** Up to three ImageNet classes the model is fairly sure of, most likely first. */
    private fun labels(src: Bitmap): List<String> = labelPool.use { i ->
        val inT = i.getInputTensor(0)
        val (h, w) = inT.shape().let { it[1] to it[2] }
        val quantized = inT.dataType() == DataType.UINT8
        val px = IntArray(w * h).also { Bitmap.createScaledBitmap(src, w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
        val input = ByteBuffer.allocateDirect(w * h * 3 * (if (quantized) 1 else 4)).order(ByteOrder.nativeOrder())
        for (c in px) for (shift in intArrayOf(16, 8, 0)) {
            val v = c shr shift and 0xFF
            if (quantized) input.put(v.toByte()) else input.putFloat((v - 127f) / 128f)
        }
        input.rewind()
        val outT = i.getOutputTensor(0)
        val n = outT.shape().last()
        val p = if (outT.dataType() == DataType.UINT8) {
            val o = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
            i.run(input, o)
            val q = outT.quantizationParams()
            FloatArray(n) { ((o.get(it).toInt() and 0xFF) - q.zeroPoint) * q.scale }
        } else {
            Array(1) { FloatArray(n) }.also { i.run(input, it) }[0]
        }
        val skip = n - imagenet.size // some exports add a "background" class first
        p.indices.filter { it >= skip && p[it] >= LABEL_MIN }.sortedByDescending { p[it] }.take(3).map { imagenet[it - skip] }
    }

    /** GantMan's classes: drawings, hentai, neutral, porn, sexy. */
    private fun nudity(src: Bitmap): Boolean {
        val bmp = Bitmap.createScaledBitmap(src, 224, 224, true)
        val px = IntArray(224 * 224).also { bmp.getPixels(it, 0, 224, 0, 0, 224, 224) }
        val input = ByteBuffer.allocateDirect(224 * 224 * 3 * 4).order(ByteOrder.nativeOrder())
        for (c in px) {
            input.putFloat((c shr 16 and 0xFF) / 255f); input.putFloat((c shr 8 and 0xFF) / 255f); input.putFloat((c and 0xFF) / 255f)
        }
        input.rewind()
        val out = Array(1) { FloatArray(5) }
        nsfwPool.use { it.run(input, out) }
        val (_, hentai, _, porn, sexy) = out[0].toList()
        return isNude(hentai, porn, sexy)
    }

    /** Explicit, or very likely suggestive. */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    /** What labelling found for one post, as kept on disk. */
    @Serializable
    data class Saved(val topics: Set<String> = emptySet(), val emotion: String? = null, val imageLabels: List<String> = emptyList(), val nudity: Boolean = false)

    /**
     * Labels by post id (+ whether its pictures were checked), kept on disk so no post is ever labelled twice, even
     * across launches. The most recently used 20,000 are kept.
     */
    private val results: LinkedHashMap<String, Saved> by lazy {
        val saved = runCatching { json.decodeFromString<Map<String, Saved>>(resultsFile.readText()) }.getOrNull().orEmpty()
        object : LinkedHashMap<String, Saved>(saved.size.coerceAtLeast(256), 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Saved>?) = size > AppConfig.LABELS_KEEP
        }.apply { putAll(saved) }
    }
    private val resultsFile get() = java.io.File(app.filesDir, "labels.json")
    private val saving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    @Volatile private var saveQueued = false

    /** Writes the labels to disk a few seconds after the latest change, at most once per few seconds. */
    private fun saveSoon() {
        if (saveQueued) return
        saveQueued = true
        saving.launch {
            kotlinx.coroutines.delay(AppConfig.SAVE_DELAY_MS)
            saveQueued = false
            val snapshot = synchronized(results) { LinkedHashMap(results) }
            runCatching { resultsFile.writeText(json.encodeToString(snapshot)) }
        }
    }

    /** Whether [id]'s pictures were already checked (this run or an earlier one). */
    fun picturesKnown(id: String) = synchronized(results) { results.containsKey(id + true) }

    /** Starts reading the saved labels from disk now, so the first feed doesn't wait for it. */
    fun warmUp() = saving.launch { synchronized(results) { results.size } }

    /**
     * Labels every post (and the post it quotes); pictures only when [images]. Results are remembered by post id.
     * [priority] is the first post's place in the download queue (lower is sooner); the rest follow in order.
     */
    suspend fun tag(posts: List<Post>, images: Boolean, priority: Int = 0): List<Post> = coroutineScope {
        posts.mapIndexed { i, p -> async { label(p, images, priority + i) } }.awaitAll()
    }

    private suspend fun label(p: Post, images: Boolean, priority: Int = 0): Post {
        // A post whose pictures were checked has its text labels too.
        synchronized(results) { results[p.id + images] ?: if (!images) results[p.id + true] else null }
            ?.let { done -> return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, quoted = p.quoted?.let { label(it, images, priority) }) }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val seen = if (!images) emptyList() else coroutineScope { p.media.take(2).map { m -> async { picture(m.thumb ?: m.url, priority) } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        synchronized(results) { results[p.id + images] = Saved(out.topics, out.emotion, out.imageLabels, out.nudity) }
        saveSoon()
        return out
    }

    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
    private const val LABEL_MIN = 0.3f
}

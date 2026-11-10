package app.marumaru

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.android.gms.tasks.Tasks
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tensorflow.lite.Interpreter

/**
 * What a post is about and how it comes across, worked out on the device; nothing is uploaded.
 *
 * - Text: the Universal Sentence Encoder (also used by For you) turns it into a vector. Topics are the nearest
 *   [Topics] by example sentences; emotion comes from a small layer trained on Google's GoEmotions dataset.
 * - Pictures: ML Kit names what's in them (those names also count toward topics), and an open MobileNet model
 *   (GantMan/nsfw_model, MIT) spots nudity.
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

    private val labeler by lazy { ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.75f).build()) }

    private val nsfw by lazy {
        val fd = app.assets.openFd("nsfw_mobilenet.tflite")
        val model = FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        // XNNPACK hits SIGILL on the arm64 emulator (ranchu), so plain kernels there.
        Interpreter(model, Interpreter.Options().setNumThreads(2).setUseXNNPACK(android.os.Build.HARDWARE != "ranchu"))
    }

    data class Picture(val labels: List<String>, val nudity: Boolean)

    /** What's in the picture at [url], from Coil's cache when the feed already loaded it. */
    suspend fun picture(url: String): Picture? {
        val bmp = withTimeoutOrNull(8_000) {
            val r = SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(url).size(320).allowHardware(false).build())
            r.image?.toBitmap()
        } ?: return null
        return withContext(Dispatchers.Default) {
            // Play Services' labeler can wait forever (e.g. its model not downloaded yet); a picture isn't worth stalling a feed.
            val labels = runCatching { Tasks.await(labeler.process(InputImage.fromBitmap(bmp, 0)), 5, java.util.concurrent.TimeUnit.SECONDS).map { it.text } }.getOrDefault(emptyList())
            Picture(labels, runCatching { nudity(bmp) }.getOrDefault(false))
        }
    }

    /** GantMan's classes: drawings, hentai, neutral, porn, sexy. */
    @Synchronized
    private fun nudity(src: Bitmap): Boolean {
        val bmp = Bitmap.createScaledBitmap(src, 224, 224, true)
        val px = IntArray(224 * 224).also { bmp.getPixels(it, 0, 224, 0, 0, 224, 224) }
        val input = ByteBuffer.allocateDirect(224 * 224 * 3 * 4).order(ByteOrder.nativeOrder())
        for (c in px) {
            input.putFloat((c shr 16 and 0xFF) / 255f); input.putFloat((c shr 8 and 0xFF) / 255f); input.putFloat((c and 0xFF) / 255f)
        }
        input.rewind()
        val out = Array(1) { FloatArray(5) }
        nsfw.run(input, out)
        val (_, hentai, _, porn, sexy) = out[0].toList()
        return isNude(hentai, porn, sexy)
    }

    /** Explicit, or very likely suggestive. */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    private val results = object : LinkedHashMap<String, Post>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Post>?) = size > 3000
    }
    private val pictures = Semaphore(3)

    /** Labels every post (and the post it quotes); pictures only when [images]. Results are remembered by post id. */
    suspend fun tag(posts: List<Post>, images: Boolean): List<Post> = coroutineScope {
        posts.map { p -> async { label(p, images) } }.awaitAll()
    }

    private suspend fun label(p: Post, images: Boolean): Post {
        synchronized(results) { results[p.id + images] }?.let { done -> return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity) }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val seen = if (!images) emptyList() else p.media.take(2).mapNotNull { m ->
            pictures.withPermit { picture(m.thumb ?: m.url) }
        }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images) })
        synchronized(results) { results[p.id + images] = out }
        return out
    }

    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

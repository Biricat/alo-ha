package app.marumaru.ai

import kotlin.concurrent.Volatile
import app.marumaru.config.AppConfig
import app.marumaru.model.Post
import app.marumaru.model.Topics
import app.marumaru.net.json
import kotlin.math.exp
import kotlin.math.sqrt
import app.marumaru.platform.Lru
import app.marumaru.platform.filesDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.readFileText
import app.marumaru.platform.writeFileText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

    /** The sentence vector for [text] (100 numbers, unit length); one model shared with For you. */
    fun embed(text: String): FloatArray? = Models.embed(text)



    private val spec by lazy { Json.decodeFromString<Spec>(Models.heads()) }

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


    data class Picture(val labels: List<String>, val nudity: Boolean)

    /** What's in the picture at [url], from the picture cache when the feed already loaded it. */
    suspend fun picture(url: String, priority: Int = 0): Picture? = Models.picture(url, priority)



    /** Explicit, or very likely suggestive. */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    /** What labelling found for one post, as kept on disk. */
    @Serializable
    data class Saved(val topics: Set<String> = emptySet(), val emotion: String? = null, val imageLabels: List<String> = emptyList(), val nudity: Boolean = false)

    /**
     * Labels by post id (+ whether its pictures were checked), kept on disk so no post is ever labelled twice, even
     * across launches. The most recently used 20,000 are kept.
     */
    private val results: Lru<String, Saved> by lazy {
        val saved = runCatching { json.decodeFromString<Map<String, Saved>>(readFileText(resultsFile)) }.getOrNull().orEmpty()
        Lru<String, Saved>(AppConfig.LABELS_KEEP).apply { saved.forEach { (k, v) -> set(k, v) } }
    }
    private val resultsFile get() = joinPath(filesDir(), "labels.json")
    private val saving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    @Volatile private var saveQueued = false

    /** Writes the labels to disk a few seconds after the latest change, at most once per few seconds. */
    private fun saveSoon() {
        if (saveQueued) return
        saveQueued = true
        saving.launch {
            kotlinx.coroutines.delay(AppConfig.SAVE_DELAY_MS)
            saveQueued = false
            val snapshot = results.snapshot()
            runCatching { writeFileText(resultsFile, json.encodeToString(snapshot)) }
        }
    }

    /** Whether [id]'s pictures were already checked (this run or an earlier one). */
    fun picturesKnown(id: String) = results.containsKey(id + true)

    /** Starts reading the saved labels from disk now, so the first feed doesn't wait for it. */
    fun warmUp() = saving.launch { results.containsKey("") }

    /**
     * Labels every post (and the post it quotes); pictures only when [images]. Results are remembered by post id.
     * [priority] is the first post's place in the download queue (lower is sooner); the rest follow in order.
     */
    suspend fun tag(posts: List<Post>, images: Boolean, priority: Int = 0): List<Post> = coroutineScope {
        posts.mapIndexed { i, p -> async { label(p, images, priority + i) } }.awaitAll()
    }

    private suspend fun label(p: Post, images: Boolean, priority: Int = 0): Post {
        // A post whose pictures were checked has its text labels too.
        (results[p.id + images] ?: if (!images) results[p.id + true] else null)
            ?.let { done -> return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, quoted = p.quoted?.let { label(it, images, priority) }) }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val seen = if (!images) emptyList() else coroutineScope { p.media.take(2).map { m -> async { picture(m.thumb ?: m.url, priority) } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        results[p.id + images] = Saved(out.topics, out.emotion, out.imageLabels, out.nudity)
        saveSoon()
        return out
    }

    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

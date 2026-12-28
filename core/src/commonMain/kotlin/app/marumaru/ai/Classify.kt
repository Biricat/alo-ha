package app.marumaru.ai

import kotlin.concurrent.Volatile
import app.marumaru.config.AppConfig
import app.marumaru.model.Post
import app.marumaru.model.imageModel
import app.marumaru.model.Topics
import app.marumaru.net.json
import kotlin.math.exp
import kotlin.math.sqrt
import app.marumaru.platform.Lru
import app.marumaru.platform.sha256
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
        val vector = if (words >= 3) embed(text) else null
        val emotion = vector?.let { emotionOf(it) }
        val about = ((if (words >= 3) text else "") + if (pictured.isEmpty()) "" else "\nA photo of " + pictured.joinToString(", ")).take(600)
        // The same words give the same vector, so they're read once.
        val topics = if (about.isBlank()) emptySet() else (if (about == text) vector else embed(about))?.let { topicsOf(it) }.orEmpty()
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

    /** Use the same reader-bound image as the displayed post. */
    private suspend fun picture(model: Any, priority: Int, nudity: Boolean, labels: Boolean): Picture? = Models.picture(model, priority, nudity, labels)



    /** Explicit, or very likely suggestive. */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    /** What labelling found for one post, as kept on disk. */
    @Serializable
    data class Saved(val topics: Set<String> = emptySet(), val emotion: String? = null, val imageLabels: List<String> = emptyList(), val nudity: Boolean = false,
        /** False when the pictures were only checked for nudity ([check]), not named yet. */
        val named: Boolean = true)

    // An edit can replace the media without changing the post id. Keep URLs and
    // account identifiers out of new picture-cache keys, including signed previews.
    internal fun pictureKey(p: Post): String {
        val identity = buildString {
            fun field(s: String) { append(s.length).append(':').append(s) }
            field(p.network.name)
            field(p.host)
            field(p.via.orEmpty())
            field(p.id)
            for (m in p.media) {
                field(m.url)
                field(m.preview.orEmpty())
                append(if (m.video) 'v' else 'i')
            }
        }
        return "media:" + sha256(identity.encodeToByteArray()).toHexString()
    }

    /** Text labels and picture verdicts share the same bounded on-device cache. */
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

    /** A cache hit must carry its verdict, even when text classification is disabled. */
    fun cachedPictures(p: Post, requireLabels: Boolean): Saved? =
        results[pictureKey(p)]?.takeIf { !requireLabels || it.named }

    /** Starts reading the saved labels from disk now, so the first feed doesn't wait for it. */
    fun warmUp() = saving.launch { results.containsKey("") }

    /**
     * Labels every post (and the post it quotes); pictures only when [images]. Results are remembered by post id.
     * [priority] is the first post's place in the download queue (lower is sooner); the rest follow in order.
     */
    suspend fun tag(posts: List<Post>, images: Boolean, priority: Int = 0): List<Post> = coroutineScope {
        posts.mapIndexed { i, p -> async { label(p, images, priority + i) } }.awaitAll()
    }

    /** The pictures of [p] that get looked at: two at most, by thumbnail (GIFs and videos by their still). */
    internal fun looked(p: Post) = p.media.take(2).mapNotNull { m ->
        p.imageModel(m.preview ?: m.url.takeIf { !m.video })
    }

    /**
     * [p] with its pictures checked for nudity and nothing else: all it needs before it can show. What's in them is
     * worked out later, by [tag]. Null when a picture couldn't be looked at, so nobody takes it for checked.
     */
    suspend fun check(p: Post, priority: Int = 0): Post? = coroutineScope {
        val quoted = p.quoted?.let { q -> check(q, priority) ?: return@coroutineScope null }
        val key = pictureKey(p)
        results[key]?.let { done -> return@coroutineScope p.copy(imageLabels = done.imageLabels, nudity = done.nudity, quoted = quoted) }
        val seen = looked(p).map { u -> async { picture(u, priority, nudity = true, labels = false) } }.awaitAll()
        if (null in seen) return@coroutineScope null
        val out = p.copy(nudity = seen.any { it!!.nudity }, quoted = quoted)
        results[key] = Saved(out.topics, out.emotion, emptyList(), out.nudity, named = false)
        saveSoon()
        out
    }

    private suspend fun label(p: Post, images: Boolean, priority: Int = 0): Post {
        val key = if (images) pictureKey(p) else p.id + false
        val cached = results[key]
        val checked = cached?.takeIf { images && !it.named }
        cached?.takeIf { it.named }
            ?.let { done -> return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, quoted = p.quoted?.let { label(it, images, priority) }) }
        val urls = if (images) looked(p) else emptyList()
        val seen = if (urls.isEmpty()) emptyList() else coroutineScope { urls.map { u -> async { picture(u, priority, nudity = checked == null, labels = true) } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = checked?.nudity ?: seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        // A partially downloaded set is never proof that all its images were checked.
        if (seen.size == urls.size) {
            results[key] = Saved(out.topics, out.emotion, out.imageLabels, out.nudity)
            saveSoon()
        }
        return out
    }

    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

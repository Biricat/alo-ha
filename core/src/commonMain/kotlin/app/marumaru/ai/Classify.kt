package app.marumaru

import kotlin.concurrent.Volatile
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * What a post is about and how it comes across, worked out on the device; nothing is uploaded.
 *
 * - Text: the platform's sentence encoder turns it into a vector. Topics are the nearest [Topics] by example
 *   sentences; emotion comes from a small layer trained on Google's GoEmotions dataset.
 * - Pictures: the platform's picture models name what's in them (those names also count toward topics) and spot nudity.
 *
 * The models themselves run in an [Engine] each platform installs; without one, posts go unlabelled.
 */
object Classify {
    /** The device's own models. */
    interface Engine {
        /** The sentence vector for [text] (100 numbers, unit length); one model shared with For you. */
        fun embed(text: String): FloatArray?

        /**
         * What's in the picture at [url] (downloaded small, from the picture cache when it's there). The download runs
         * inside [downloading] with [priority]; the models run after, outside it.
         */
        suspend fun picture(url: String, priority: Int): Picture?

        /** The topic and emotion heads (classifiers.json). */
        fun heads(): String
    }

    @Volatile private var engine: Engine? = null

    fun install(e: Engine) { engine = e }

    @Serializable
    private data class Spec(val center: List<Float>, val topics: Map<String, List<Float>>, val emotion: Head)

    @Serializable
    private data class Head(val names: List<String>, val w1: List<List<Float>>, val b1: List<Float>, val w2: List<List<Float>>, val b2: List<Float>)

    fun embed(text: String): FloatArray? = engine?.embed(text)

    private val spec by lazy { json.decodeFromString<Spec>(engine!!.heads()) }

    data class Labels(val topics: Set<String>, val emotion: String?)

    /** Topics and emotion for [text], plus what's pictured in [pictured]. Too-short text says nothing. */
    fun text(text: String, pictured: List<String> = emptyList()): Labels {
        val words = text.split(spaces).count { w -> w.any { it.isLetter() } }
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

    data class Picture(val labels: List<String>, val nudity: Boolean)

    /** Explicit, or very likely suggestive (GantMan's classes). */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    /** What labelling found for one post, as kept on disk. */
    @Serializable
    data class Saved(
        val topics: Set<String> = emptySet(), val emotion: String? = null, val imageLabels: List<String> = emptyList(), val nudity: Boolean = false,
    )

    /**
     * Labels by post id (+ whether its pictures were checked), kept on disk so no post is ever labelled twice, even
     * across launches. The most recently used 20,000 are kept.
     */
    private val results: LinkedHashMap<String, Saved> by lazy {
        LinkedHashMap(runCatching { json.decodeFromString<Map<String, Saved>>(readFileText(resultsFile)!!) }.getOrNull().orEmpty())
    }
    private val resultsFile get() = joinPath(filesDir(), "labels.json")
    private val lock = Lock()
    private val saving = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @kotlin.concurrent.Volatile private var saveQueued = false

    /** [key]'s labels, now the most recently used. */
    private fun saved(key: String): Saved? = lock.withLock { results.remove(key)?.also { results[key] = it } }

    private fun keep(key: String, s: Saved) {
        lock.withLock {
            results.remove(key)
            results[key] = s
            while (results.size > RECENT) results.remove(results.keys.first())
        }
        saveSoon()
    }

    /** Writes the labels to disk a few seconds after the latest change, at most once per few seconds. */
    private fun saveSoon() {
        if (saveQueued) return
        saveQueued = true
        saving.launch {
            delay(3_000)
            saveQueued = false
            val snapshot = lock.withLock { LinkedHashMap(results) }
            runCatching { writeFileText(resultsFile, json.encodeToString(snapshot)) }
        }
    }

    /** Whether [id]'s pictures were already checked (this run or an earlier one). */
    fun picturesKnown(id: String) = lock.withLock { results.containsKey(id + true) }

    /** Starts reading the saved labels from disk now, so the first feed doesn't wait for it. */
    fun warmUp() = saving.launch { lock.withLock { results.size } }

    /**
     * Labels every post (and the post it quotes); pictures only when [images]. Results are remembered by post id.
     * [priority] is the first post's place in the download queue (lower is sooner); the rest follow in order.
     */
    suspend fun tag(posts: List<Post>, images: Boolean, priority: Int = 0): List<Post> {
        if (engine == null) return posts
        return coroutineScope { posts.mapIndexed { i, p -> async { label(p, images, priority + i) } }.awaitAll() }
    }

    private suspend fun label(p: Post, images: Boolean, priority: Int = 0): Post {
        // A post whose pictures were checked has its text labels too.
        (saved(p.id + images) ?: if (!images) saved(p.id + true) else null)
            ?.let { done ->
                if (filters.isNotEmpty()) saving.launch { vector(filterText(p)) }
                return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, quoted = p.quoted?.let { label(it, images, priority) })
            }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val e = engine ?: return p
        val seen = if (!images) emptyList() else coroutineScope { p.media.take(2).map { m -> async { e.picture(m.thumb ?: m.url, priority) } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        keep(p.id + images, Saved(out.topics, out.emotion, out.imageLabels, out.nudity))
        if (filters.isNotEmpty()) withContext(Dispatchers.Default) { vector(filterText(p)) }
        return out
    }

    /** The person's own topic filters ("crypto hype", "dunking on people"), set by the app as they change. */
    @Volatile var filters: Set<String> = emptySet()
        set(v) {
            field = v
            saving.launch { v.forEach { vector(it) } }
        }

    private val vectorsOf = SafeMap<String, FloatArray?>()

    private fun vector(text: String): FloatArray? = vectorsOf.getOrPut(text) { embed(text.take(600)) }.also { if (vectorsOf.size > 5000) vectorsOf.clear() }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var d = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return if (na == 0.0 || nb == 0.0) 0.0 else d / sqrt(na * nb)
    }

    /** The same from vectors already worked out (in the background, while labelling); null when they aren't yet. */
    private fun closenessNow(text: String, filter: String): Double? {
        val a = vectorsOf[text] ?: return null
        val b = vectorsOf[filter] ?: return null
        return cosine(a, b)
    }

    private fun filterText(p: Post) = listOfNotNull(p.title, p.text).joinToString("\n")

    /**
     * Whether one of [filters] hides [p]: by meaning, comparing the filter's vector with the post's (the small sentence
     * encoder's). Drawing a list never computes vectors:
     * they come from labelling, which runs ahead of the feed.
     */
    fun hiddenBy(p: Post, filters: Set<String>): Boolean {
        if (filters.isEmpty()) return false
        val text = filterText(p)
        return filters.any { f -> (closenessNow(text, f) ?: 0.0) >= FILTER_ALONE }
    }

    /**
     * Pictures checked at once, most urgent first: what's on screen or next (a low priority number) before what's
     * further down or in another tab. A plain queue let background work starve what you were about to see.
     */
    private val downloads = Ranked(48)

    /** Runs a picture's download holding one of the 48 places, most urgent [priority] first (as before 0.4). */
    suspend fun <T> downloading(priority: Int, block: suspend () -> T): T = downloads.run(priority, block)

    /** Like a semaphore, but whoever waits with the lowest priority gets in first (first come among equals). */
    internal class Ranked(private var free: Int) {
        private val waiting = mutableListOf<Pair<Long, kotlinx.coroutines.CompletableDeferred<Unit>>>()
        private val lock = Lock()
        private var seq = 0L

        suspend fun <T> run(priority: Int, block: suspend () -> T): T {
            val turn = lock.withLock {
                if (free > 0) { free--; null }
                else kotlinx.coroutines.CompletableDeferred<Unit>().also { d ->
                    val key = priority.coerceAtLeast(0).toLong() * 1_000_000_000L + seq++
                    waiting.add(waiting.indexOfFirst { it.first > key }.let { if (it < 0) waiting.size else it }, key to d)
                }
            }
            if (turn != null) try {
                turn.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Given up while waiting: leave the queue, or pass on the turn if it had just arrived.
                if (!lock.withLock { waiting.removeAll { it.second === turn } }) release()
                throw e
            }
            try { return block() } finally { release() }
        }

        private fun release() = lock.withLock { waiting.removeFirstOrNull()?.second?.complete(Unit) ?: run { free++ } }
    }

    // Two keys per post (text labels, and labels with pictures) for several thousand posts; each entry is small.
    private const val RECENT = 20_000
    /** How close in meaning a post must be to a filter to be hidden. */
    private const val FILTER_ALONE = 0.45
    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

// Compiled once, not on every call.
private val spaces = Regex("\\s+")

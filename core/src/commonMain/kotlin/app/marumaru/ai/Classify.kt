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

        /** What's in the picture at [url] (downloaded small, from the picture cache when it's there). */
        suspend fun picture(url: String): Picture?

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

    data class Picture(val labels: List<String>, val nudity: Boolean)

    /** Explicit, or very likely suggestive (GantMan's classes). */
    fun isNude(hentai: Float, porn: Float, sexy: Float) = hentai + porn >= 0.6f || hentai + porn + sexy >= 0.85f

    /** What labelling found for one post, as kept on disk. */
    @Serializable
    data class Saved(
        val topics: Set<String> = emptySet(), val emotion: String? = null, val imageLabels: List<String> = emptyList(), val nudity: Boolean = false,
        /** The language model's description ([Understand.about]), added once it has run. */
        val about: String? = null,
        /** The model's answers for the person's filters (filter → hide), kept so each is asked once. */
        val verdicts: Map<String, Boolean> = emptyMap(),
    )

    /**
     * Labels by post id (+ whether its pictures were checked), kept in the user database so no post is ever labelled
     * twice, even across launches. The newest few thousand also stay in memory for instant reads while scrolling.
     */
    private val recent = LinkedHashMap<String, Saved>()
    private val lock = Lock()
    private val saving = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun remember(key: String, s: Saved) = lock.withLock {
        recent.remove(key)
        recent[key] = s
        if (recent.size > RECENT) recent.remove(recent.keys.first())
    }

    private fun saved(key: String): Saved? = lock.withLock { recent[key] }
        ?: runCatching { Databases.user.userQueries.label(key).executeAsOneOrNull()?.let { json.decodeFromString<Saved>(it) } }.getOrNull()?.also { remember(key, it) }

    private val writes = Batched<Pair<String, Saved>> { batch ->
        val q = Databases.user.userQueries
        val now = nowMillis()
        q.transaction { batch.forEach { (k, s) -> q.putLabel(k, json.encodeToString(s), now) } }
    }

    private fun keep(key: String, s: Saved) {
        remember(key, s)
        writes.add(key to s)
    }

    /** Whether [id]'s pictures were already checked (this run or an earlier one). */
    fun picturesKnown(id: String) = saved(id + true) != null

    /** Opens the database now, so the first feed doesn't wait for it. */
    fun warmUp() = saving.launch { runCatching { Databases.user } }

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
                if (done.about == null) describeLater(p, done.imageLabels, priority)
                if (filters.isNotEmpty()) saving.launch { vector(done.about ?: filterText(p)) }
                return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, about = done.about ?: about(p.id), quoted = p.quoted?.let { label(it, images, priority) })
            }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val e = engine ?: return p
        val seen = if (!images) emptyList() else coroutineScope { p.media.take(2).map { m -> async { downloads.run(priority) { e.picture(m.thumb ?: m.url) } } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        keep(p.id + images, Saved(out.topics, out.emotion, out.imageLabels, out.nudity))
        if (filters.isNotEmpty()) withContext(Dispatchers.Default) { vector(filterText(p)) }
        describeLater(p, labels, priority)
        return out
    }

    /**
     * Descriptions by the language model, one post at a time (it's the slowest step), nearest first. Feeds never wait
     * for it: the description is kept and read back by For you and filters ([about]).
     */
    private val thinking = Ranked(1)
    private val describing = SafeMap<String, Boolean>()

    private fun describeLater(p: Post, pictured: List<String>, priority: Int) {
        if (Understand.model == null || about(p.id) != null) return
        // On battery only what's near the screen is described; further down waits for charging (or until it comes near).
        if (priority >= NEAR && !charging()) return
        if (describing.putIfAbsent(p.id, true) != null) return
        saving.launch {
            try {
                thinking.run(priority) {
                    val about = Understand.about(p, pictured) ?: return@run
                    keep(p.id + ABOUT, Saved(about = about))
                    vector(about)
                    // The person's filters are checked now, ahead of the post being shown, so nothing vanishes from the screen.
                    judgeAll(p.id, about)
                }
            } finally { describing.remove(p.id) }
        }
    }

    /** [id]'s description by the language model, once it has one. */
    fun about(id: String): String? = saved(id + ABOUT)?.about

    /** The person's own topic filters ("crypto hype", "dunking on people"), set by the app as they change. */
    @Volatile var filters: Set<String> = emptySet()
        set(v) { field = v; saving.launch { v.forEach { vector(it) } } }

    private val vectorsOf = SafeMap<String, FloatArray?>()

    private fun vector(text: String): FloatArray? = vectorsOf.getOrPut(text) { embed(text.take(600)) }.also { if (vectorsOf.size > 5000) vectorsOf.clear() }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var d = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return if (na == 0.0 || nb == 0.0) 0.0 else d / sqrt(na * nb)
    }

    /** How close [text] is in meaning to [filter], 0..1. */
    private fun closeness(text: String, filter: String): Double? {
        val a = vector(text) ?: return null
        val b = vector(filter) ?: return null
        return cosine(a, b)
    }

    /** The same from vectors already worked out (in the background, while labelling); null when they aren't yet. */
    private fun closenessNow(text: String, filter: String): Double? {
        val a = vectorsOf[text] ?: return null
        val b = vectorsOf[filter] ?: return null
        return cosine(a, b)
    }

    private fun filterText(p: Post) = listOfNotNull(p.title, p.text).joinToString("\n")

    /** Asks the model about every filter whose answer for [id] isn't known and that's close enough to be in doubt. */
    internal suspend fun judgeAll(id: String, about: String) {
        val known = saved(id + JUDGED)?.verdicts.orEmpty()
        val asked = filters.filter { it !in known && (closeness(about, it) ?: 0.0) >= FILTER_DOUBT }
            .mapNotNull { f -> Understand.judge(about, f)?.let { f to it } }
        if (asked.isNotEmpty()) keep(id + JUDGED, Saved(verdicts = known + asked))
    }

    /**
     * Whether one of [filters] hides [p]: the model's answer where it gave one; otherwise by meaning, comparing the
     * filter with the post's description (or its own words).
     */
    fun hiddenBy(p: Post, filters: Set<String>): Boolean {
        if (filters.isEmpty()) return false
        val verdicts = saved(p.id + JUDGED)?.verdicts.orEmpty()
        val about = p.about ?: about(p.id)
        val text = about ?: filterText(p)
        // Drawing a list never computes vectors: they come from labelling, which runs ahead of the feed.
        return filters.any { f ->
            verdicts[f] ?: ((closenessNow(text, f) ?: 0.0) >= if (about != null && Understand.model != null) FILTER_SURE else FILTER_ALONE)
        }
    }

    /**
     * Pictures checked at once, most urgent first: what's on screen or next (a low priority number) before what's
     * further down or in another tab. A plain queue let background work starve what you were about to see.
     */
    private val downloads = Ranked(48)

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

    private const val RECENT = 3_000
    /** Descriptions are kept under their own key, so a post's pictures and its description are checked independently. */
    private const val ABOUT = ":about"
    private const val JUDGED = ":judged"
    /** Posts this far down a page or further are described only while charging. */
    private const val NEAR = 30
    // shortcut: closeness thresholds set by hand on sample posts; tune with real filters and posts.
    /** Close enough that the model is asked. */
    private const val FILTER_DOUBT = 0.25
    /** Close enough to hide while the model hasn't answered yet. */
    private const val FILTER_SURE = 0.6
    /** Without a model, closeness alone decides. */
    private const val FILTER_ALONE = 0.45
    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

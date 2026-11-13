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

    /** Remembered "not in the database", so a miss is looked up once, not on every redraw. */
    private val MISSING = Saved()

    /** From memory only: what drawing a list may read (it must never wait on the database). */
    private fun known(key: String): Saved? = lock.withLock { recent[key] }?.takeIf { it !== MISSING }

    /** From memory, else the database (once per key; [keep] replaces the marker when labels arrive). */
    private fun saved(key: String): Saved? {
        lock.withLock { recent[key] }?.let { return it.takeIf { s -> s !== MISSING } }
        val s = runCatching { Databases.user.userQueries.label(key).executeAsOneOrNull()?.let { json.decodeFromString<Saved>(it) } }.getOrNull()
        remember(key, s ?: MISSING)
        return s
    }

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
        // Labels are read from the database here, so never on the main thread.
        val out = withContext(Dispatchers.IO) { posts.mapIndexed { i, p -> async { label(p, images, priority + i) } }.awaitAll() }
        understand(out)
        return out
    }

    /** Meaning vectors by post id, from the embedding model ([Understand]); For you and filters read them. */
    private val meanings = SafeMap<String, FloatArray>()
    /** The person's filters as meaning vectors (embedded as queries). */
    private val filterMeanings = SafeMap<String, FloatArray>()

    /** [id]'s meaning vector, once the embedding model has read it. */
    fun meaningOf(id: String): FloatArray? = meanings[id]

    /**
     * Reads [posts] with the embedding model. With filters set, the first ones (what's about to be on screen) are read
     * before the feed shows them, so nothing disappears once shown; the rest, and everything without filters, in the
     * background.
     */
    private suspend fun understand(posts: List<Post>) {
        val e = Understand.embedder ?: return
        val todo = posts.filter { meaningOf(it.id) == null && Understand.textOf(it).isNotEmpty() }
        if (todo.isEmpty()) return
        if (meanings.size > MEANINGS_KEEP) meanings.clear()
        suspend fun read(batch: List<Post>) {
            val v = runCatching { e.embed(batch.map(Understand::textOf), query = false) }.getOrNull() ?: return
            batch.zip(v).forEach { (p, m) -> meanings[p.id] = m }
        }
        if (filters.isNotEmpty()) {
            embedFilters(e)
            read(todo.take(FIRST))
            saving.launch { todo.drop(FIRST).chunked(FIRST).forEach { read(it) } }
        } else saving.launch { todo.chunked(FIRST).forEach { read(it) } }
    }

    private suspend fun embedFilters(e: Understand.Embedder) {
        val missing = filters.filter { filterMeanings[it] == null }
        if (missing.isEmpty()) return
        runCatching { e.embed(missing, query = true) }.getOrNull()?.let { v -> missing.zip(v).forEach { (f, m) -> filterMeanings[f] = m } }
    }

    private suspend fun label(p: Post, images: Boolean, priority: Int = 0): Post {
        // A post whose pictures were checked has its text labels too.
        (saved(p.id + images) ?: if (!images) saved(p.id + true) else null)
            ?.let { done ->
                if (filters.isNotEmpty() && Understand.embedder == null) saving.launch { vector(filterText(p)) }
                return p.copy(topics = done.topics, emotion = done.emotion, imageLabels = done.imageLabels, nudity = done.nudity, quoted = p.quoted?.let { label(it, images, priority) })
            }
        // Two pictures at most, by thumbnail (GIFs and videos by their still).
        val e = engine ?: return p
        val seen = if (!images) emptyList() else coroutineScope { p.media.take(2).map { m -> async { downloads.run(priority) { e.picture(m.thumb ?: m.url) } } }.awaitAll().filterNotNull() }
        val labels = seen.flatMap { it.labels }.distinct()
        val l = withContext(Dispatchers.Default) { text(listOfNotNull(p.title, p.cw, p.text).joinToString("\n"), labels) }
        val out = p.copy(topics = l.topics, emotion = l.emotion, imageLabels = labels, nudity = seen.any { it.nudity }, quoted = p.quoted?.let { label(it, images, priority) })
        keep(p.id + images, Saved(out.topics, out.emotion, out.imageLabels, out.nudity))
        if (filters.isNotEmpty() && Understand.embedder == null) withContext(Dispatchers.Default) { vector(filterText(p)) }
        return out
    }

    /** The person's own topic filters ("crypto hype", "dunking on people"), set by the app as they change. */
    @Volatile var filters: Set<String> = emptySet()
        set(v) {
            field = v
            saving.launch { Understand.embedder?.let { embedFilters(it) } ?: v.forEach { vector(it) } }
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
     * Whether one of [filters] hides [p]: by meaning, comparing the filter's vector with the post's (the embedding
     * model's where it has read the post, else the small sentence encoder's). Drawing a list never computes vectors:
     * they come from labelling, which runs ahead of the feed.
     */
    fun hiddenBy(p: Post, filters: Set<String>): Boolean {
        if (filters.isEmpty()) return false
        val m = meaningOf(p.id)
        if (m != null) return filters.any { f -> filterMeanings[f]?.let { cosine(m, it) >= MEANING_MATCH } == true }
        val text = filterText(p)
        return filters.any { f -> (closenessNow(text, f) ?: 0.0) >= FILTER_ALONE }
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

    // Two keys per post (text labels, and labels with pictures) for several thousand posts; each entry is small.
    private const val RECENT = 20_000
    /** Meaning vectors kept in memory (768 floats each). */
    private const val MEANINGS_KEEP = 5_000
    /** Posts read before a page shows when filters are set: about what fits on screen. */
    private const val FIRST = 16
    // Measured on sample posts and filters with EmbeddingGemma: matching pairs scored 0.33 and up, unrelated ones 0.26 at most.
    private const val MEANING_MATCH = 0.30
    /** Without a model, closeness alone decides. */
    private const val FILTER_ALONE = 0.45
    private const val TOPIC_MIN = 0.35
    private const val EMOTION_MIN = 0.55
}

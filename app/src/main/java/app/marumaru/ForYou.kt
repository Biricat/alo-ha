package app.marumaru

import android.content.Context
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tanh
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The For you feed's ranking, learned on the device and never uploaded. Modelled on X's open-sourced For You
 * pipeline (github.com/xai-org/x-algorithm, and Twitter's 2023 heavy ranker), scaled down to run on a phone:
 *
 * 1. **Predict each action.** One small logistic model per [Action] (like, reply, repost, quote, bookmark or share,
 *    open, media, profile, dwell, scroll past, not interested), over a shared feature vector: closeness to what you
 *    engaged with (sentence embeddings, weighted by how strong the action was and fading over two weeks), closeness
 *    to what you rejected, topic and emotion affinity, author and network affinity, whether you follow the source,
 *    engagement velocity, age, and the post's shape.
 * 2. **Blend them** with fixed weights, as X does: `score = Σ weight(action) × P(action)`. Replies and quotes count
 *    most, "not interested" counts strongly against.
 * 3. **Adjust:** repeated authors decay to a floor; posts from outside what you follow are discounted (replies and
 *    reposts from inside a little); authors you haven't been shown get a lift.
 * 4. **Filter:** already-shown posts, duplicate reposts, extra branches of one conversation, and (while enough remain)
 *    out-of-network posts older than three days.
 *
 * Each model learns online from what you do. An action trains its own model toward yes; scrolling past trains every
 * engagement model a little toward no.
 */
class ForYou(ctx: Context) {
    /** What you can do with a post, each with its own model. [weight] blends its prediction into the score. */
    enum class Action(val weight: Double, val strength: Double, val positive: Boolean) {
        Like(1.0, 1.0, true),
        Reply(5.0, 1.5, true),
        Repost(1.0, 1.0, true),
        Quote(5.0, 1.5, true),
        Bookmark(2.0, 1.2, true), // bookmarks and shares: X weights share 2.1
        Open(0.3, 0.5, true),
        Media(0.3, 0.4, true),
        Profile(1.0, 0.6, true),
        Dwell(0.5, 0.4, true),
        Skip(-0.3, 0.15, false), // X's "not dwelled"
        NotInterested(-20.0, 2.0, false),
    }

    @Serializable
    private data class State(
        /** Per [Action] name: that model's weights over the features. */
        val heads: Map<String, List<Double>> = emptyMap(),
        // What you engaged with and what you rejected: embeddings, a short excerpt each (so you can see and remove
        // them), how strong the action was, and when.
        val liked: List<List<Float>> = emptyList(),
        val likedText: List<String> = emptyList(),
        val likedWeight: List<Double> = emptyList(),
        val likedAt: List<Long> = emptyList(),
        val disliked: List<List<Float>> = emptyList(),
        val dislikedText: List<String> = emptyList(),
        val dislikedAt: List<Long> = emptyList(),
        val authors: Map<String, Double> = emptyMap(),
        val networks: Map<String, Double> = emptyMap(),
        val topics: Map<String, Double> = emptyMap(),
        val emotions: Map<String, Double> = emptyMap(),
        /** Authors For you has shown you; anyone else gets the new-author lift. */
        val shownAuthors: List<String> = emptyList(),
        val updates: Int = 0,
        /** Your own nudges on top of what the model learned, by [Knob] name, -1..1. */
        val knobs: Map<String, Double> = emptyMap(),
        /** Your per-network nudges, -1 (less) .. 1 (more). */
        val networkBias: Map<String, Double> = emptyMap(),
        /** People you said not to recommend ([personKey]); their posts sink in For you. */
        val lessAuthors: Set<String> = emptySet(),
    )

    /** What you can see and steer. */
    enum class Knob(val label: String, val feature: Int, val scale: Double) {
        Popular("Popular posts", F_VELOCITY, 2.0),
        Fresh("Newer posts", F_AGE, -2.0),
        Media("Photos and videos", F_MEDIA, 1.5),
        Replies("Replies", F_REPLY, 1.5),
        Reposts("Reposts and boosts", F_REPOST, 1.5),
    }

    data class Summary(
        val liked: List<String>,
        val disliked: List<String>,
        val authors: List<Pair<String, Double>>,
        val networks: Map<Network, Double>,
        val knobs: Map<Knob, Double>,
        val networkBias: Map<Network, Double>,
        val updates: Int,
        val lessAuthors: List<String>,
    )

    private val file = File(ctx.filesDir, "foryou.json")
    private val codec = Json { ignoreUnknownKeys = true }
    private var state = (runCatching { codec.decodeFromString<State>(file.readText()) }.getOrNull() ?: State()).let(::aligned)
    private val lock = Mutex()
    private val random = java.util.Random()
    private val vectors = HashMap<String, FloatArray?>()

    init { Classify.init(ctx) }

    val trainedOn get() = state.updates

    private fun embed(p: Post): FloatArray? = vectors.getOrPut(p.id) {
        val text = listOfNotNull(p.title, p.text, p.community).joinToString("\n").take(400)
        if (text.length < 8) null else Classify.embed(text)
    }.also { if (vectors.size > 4000) vectors.clear() }

    private fun features(p: Post, now: Instant, inNetwork: Boolean): DoubleArray {
        val v = embed(p)
        val ageHours = Duration.between(p.createdAt, now).toMinutes().coerceAtLeast(0) / 60.0
        val engagement = (p.appreciations ?: 0) + 2 * (p.forwards ?: 0) + (p.replies ?: 0)
        val nowMs = now.toEpochMilli()
        return DoubleArray(FEATURES).also { x ->
            x[F_BIAS] = 1.0
            x[F_LIKE_SIM] = v?.let { similarity(it, state.liked, state.likedWeight, state.likedAt, nowMs) } ?: 0.0
            x[F_DISLIKE_SIM] = v?.let { similarity(it, state.disliked, null, state.dislikedAt, nowMs) } ?: 0.0
            x[F_TOPIC] = tanh(p.topics.sumOf { state.topics[it] ?: 0.0 } / 3)
            x[F_EMOTION] = tanh((p.emotion?.let { state.emotions[it] } ?: 0.0) / 3)
            x[F_AUTHOR] = ln(1 + (state.authors[authorKey(p)] ?: 0.0).coerceAtLeast(0.0))
            x[F_NETWORK] = ln(1 + (state.networks[p.network.name] ?: 0.0)) / 3
            x[F_IN_NETWORK] = if (inNetwork) 1.0 else 0.0
            // Engagement per hour of age: a post catching on now beats an old one with the same totals.
            x[F_VELOCITY] = ln(1.0 + engagement / (ageHours + 2)) / 4
            x[F_AGE] = ln(1 + ageHours) / 3
            x[F_MEDIA] = if (p.media.isNotEmpty()) 1.0 else 0.0
            x[F_VIDEO] = if (p.media.any { it.video }) 1.0 else 0.0
            x[F_REPLY] = if (p.isReply) 1.0 else 0.0
            x[F_REPOST] = if (p.repostBy != null) 1.0 else 0.0
            x[F_LINK] = if (p.card != null || p.links.isNotEmpty()) 1.0 else 0.0
            x[F_LENGTH] = (p.text.length / 500.0).coerceAtMost(1.0)
        }
    }

    private fun authorKey(p: Post) = personKey(p.network, p.handle)

    private fun head(a: Action) = state.heads[a.name]?.takeIf { it.size == FEATURES } ?: prior(a)

    private fun predict(a: Action, x: DoubleArray): Double {
        val w = head(a)
        return 1 / (1 + exp(-x.indices.sumOf { x[it] * w[it] }))
    }

    /** X's value model: each action's predicted chance, times how much that action is worth. */
    private fun value(x: DoubleArray) = Action.entries.sumOf { it.weight * predict(it, x) }

    /** The blended prediction plus your own nudges (knobs, network preferences, people not to recommend). */
    private fun score(p: Post, x: DoubleArray): Double =
        value(x) + Knob.entries.sumOf { k -> (state.knobs[k.name] ?: 0.0) * k.scale * x[k.feature] } * 0.3 +
            (state.networkBias[p.network.name] ?: 0.0) * 0.6 -
            (if (authorKey(p) in state.lessAuthors) 2.0 else 0.0)

    /**
     * Orders [posts] for For you. [inNetwork] are the ids that came from your own timelines (people you follow);
     * [shownBefore] sink, so a refresh brings something new to the top.
     */
    suspend fun rank(posts: List<Post>, shownBefore: Set<String> = emptySet(), inNetwork: Set<String> = emptySet()): List<Post> = lock.withLock {
        val now = Instant.now()
        val pool = eligible(posts, now, inNetwork)
        val known = state.shownAuthors.toHashSet()
        val scored = pool.map { p ->
            val inNet = p.id in inNetwork
            var s = score(p, features(p, now, inNet))
            // X's adjustments: out-of-network discount (and a smaller one for replies and reposts from inside),
            // and a lift for authors you haven't been shown yet.
            s = adjust(s, when {
                !inNet && inNetwork.isNotEmpty() -> OON_FACTOR
                inNet && (p.isReply || p.repostBy != null) -> IN_NETWORK_REPLY_FACTOR
                else -> 1.0
            })
            if (authorKey(p) !in known) s = adjust(s, NEW_AUTHOR_FACTOR)
            // A little randomness explores beyond the favourites and reshuffles each refresh.
            p to s + random.nextGaussian() * 0.05 - if (p.id in shownBefore) 3.0 else 0.0
        }.toMutableList()
        // Author diversity: each further post by an author is worth less (down to a floor), so one prolific
        // account can't fill the screen; networks take turns a little too.
        val out = mutableListOf<Post>()
        val perAuthor = HashMap<String, Int>()
        while (scored.isNotEmpty()) {
            val recent = out.takeLast(4)
            val pick = scored.indices.maxBy { i ->
                val p = scored[i].first
                val decay = AUTHOR_DECAY.pow(perAuthor[authorKey(p)] ?: 0).coerceAtLeast(AUTHOR_FLOOR)
                adjust(scored[i].second, decay) - 0.1 * recent.count { it.network == p.network }
            }
            val p = scored.removeAt(pick).first
            perAuthor.merge(authorKey(p), 1, Int::plus)
            out += p
        }
        out
    }

    /** X's pre-scoring filters that make sense here: duplicate reposts, conversation branches, stale out-of-network posts. */
    private fun eligible(posts: List<Post>, now: Instant, inNetwork: Set<String>): List<Post> {
        val unique = posts.distinctBy { it.id }
            // The same post reposted by several people: keep one.
            .distinctBy { p -> if (p.repostBy != null) p.url ?: p.id else p.id }
            // One branch per conversation.
            .distinctBy { p -> p.replyRoot?.first ?: p.threadId?.takeIf { p.isReply }?.let { "${p.network}:$it" } ?: p.id }
        val fresh = unique.filter { p -> p.id in inNetwork || Duration.between(p.createdAt, now).toHours() < OON_MAX_AGE_HOURS }
        return if (fresh.size >= 20) fresh else unique
    }

    /** Scales a score that can be negative: a factor below 1 always lowers it, above 1 always raises it. */
    private fun adjust(s: Double, f: Double) = if (s >= 0) s * f else s / f

    /** Remembers which authors For you has shown, for the new-author lift. */
    suspend fun shown(posts: List<Post>) = lock.withLock {
        state = state.copy(shownAuthors = (state.shownAuthors + posts.map(::authorKey)).distinct().takeLast(3000))
    }

    /** One step of online learning from [a] on [p]. */
    suspend fun learn(p: Post, a: Action, inNetwork: Boolean = false) = lock.withLock {
        val x = features(p, Instant.now(), inNetwork)
        val heads = state.heads.toMutableMap()
        fun step(h: Action, label: Double, weight: Double) {
            val w = head(h)
            val err = label - predict(h, x)
            heads[h.name] = w.mapIndexed { i, wi -> wi + 0.05 * weight * err * x[i] - 1e-4 * wi }
        }
        step(a, 1.0, 1.0)
        when {
            // Scrolled past: every engagement model learns "not this" a little.
            a == Action.Skip -> Action.entries.filter { it.positive }.forEach { step(it, 0.0, 0.3) }
            a == Action.NotInterested -> Action.entries.filter { it.positive }.forEach { step(it, 0.0, 1.0) }
            // Engaging means it wasn't something to scroll past or reject.
            a.positive -> { step(Action.Skip, 0.0, 0.3); step(Action.NotInterested, 0.0, 0.2) }
        }
        val v = embed(p)?.toList()
        val excerpt = listOfNotNull(p.title, p.text).joinToString(" · ").replace('\n', ' ').take(90)
        val now = System.currentTimeMillis()
        val keep = v != null && a.strength >= 0.5
        val like = keep && a.positive
        val dislike = keep && a == Action.NotInterested
        val signed = if (a.positive) a.strength else -a.strength
        // Older affinities fade a little with every action, so tastes can change.
        fun Map<String, Double>.bump(keys: Collection<String>, by: Double) =
            mapValues { it.value * 0.998 }.toMutableMap().also { m -> keys.forEach { k -> m[k] = (m[k] ?: 0.0) + by } }.filterValues { kotlin.math.abs(it) > 0.01 }
        state = state.copy(
            heads = heads,
            liked = if (like) (state.liked + listOf(v!!)).takeLast(300) else state.liked,
            likedText = if (like) (state.likedText + excerpt).takeLast(300) else state.likedText,
            likedWeight = if (like) (state.likedWeight + a.strength).takeLast(300) else state.likedWeight,
            likedAt = if (like) (state.likedAt + now).takeLast(300) else state.likedAt,
            disliked = if (dislike) (state.disliked + listOf(v!!)).takeLast(100) else state.disliked,
            dislikedText = if (dislike) (state.dislikedText + excerpt).takeLast(100) else state.dislikedText,
            dislikedAt = if (dislike) (state.dislikedAt + now).takeLast(100) else state.dislikedAt,
            authors = if (a == Action.Skip) state.authors else state.authors.bump(listOf(authorKey(p)), signed),
            networks = if (a.positive) state.networks + (p.network.name to (state.networks[p.network.name] ?: 0.0) + a.strength) else state.networks,
            topics = if (a == Action.Skip) state.topics else state.topics.bump(p.topics, signed),
            emotions = if (a == Action.Skip) state.emotions else state.emotions.bump(listOfNotNull(p.emotion), signed),
            updates = state.updates + 1,
        )
        if (state.updates % 5 == 0) save()
    }

    fun summary() = Summary(
        liked = state.likedText.reversed(),
        disliked = state.dislikedText.reversed(),
        authors = state.authors.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(30).map { it.key to it.value },
        networks = state.networks.mapNotNull { (k, v) -> runCatching { Network.valueOf(k) to v }.getOrNull() }.toMap(),
        knobs = Knob.entries.associateWith { state.knobs[it.name] ?: 0.0 },
        networkBias = Network.entries.associateWith { state.networkBias[it.name] ?: 0.0 },
        updates = state.updates,
        lessAuthors = state.lessAuthors.sorted(),
    )

    /** [index] counts from the newest, as [summary] lists them. */
    suspend fun forgetLiked(index: Int) = lock.withLock {
        val i = state.liked.size - 1 - index
        fun <T> List<T>.drop(i: Int) = filterIndexed { j, _ -> j != i }
        if (i in state.liked.indices) state = state.copy(
            liked = state.liked.drop(i), likedText = state.likedText.drop(i), likedWeight = state.likedWeight.drop(i), likedAt = state.likedAt.drop(i),
        )
        save()
    }

    suspend fun forgetDisliked(index: Int) = lock.withLock {
        val i = state.disliked.size - 1 - index
        fun <T> List<T>.drop(i: Int) = filterIndexed { j, _ -> j != i }
        if (i in state.disliked.indices) state = state.copy(disliked = state.disliked.drop(i), dislikedText = state.dislikedText.drop(i), dislikedAt = state.dislikedAt.drop(i))
        save()
    }

    suspend fun recommendLess(p: Post, on: Boolean) = lock.withLock {
        val k = authorKey(p)
        state = state.copy(lessAuthors = if (on) state.lessAuthors + k else state.lessAuthors - k, authors = if (on) state.authors - k else state.authors)
        save()
    }

    suspend fun allowAuthor(key: String) = lock.withLock { state = state.copy(lessAuthors = state.lessAuthors - key); save() }

    suspend fun forgetAuthor(key: String) = lock.withLock { state = state.copy(authors = state.authors - key); save() }

    suspend fun setKnob(k: Knob, v: Double) = lock.withLock { state = state.copy(knobs = state.knobs + (k.name to v.coerceIn(-1.0, 1.0))); save() }

    suspend fun setNetworkBias(n: Network, v: Double) = lock.withLock { state = state.copy(networkBias = state.networkBias + (n.name to v.coerceIn(-1.0, 1.0))); save() }

    suspend fun reset() = lock.withLock {
        state = State()
        save()
    }

    fun save() {
        runCatching { file.writeText(codec.encodeToString(state)) }
    }

    companion object {
        const val F_BIAS = 0
        const val F_LIKE_SIM = 1
        const val F_DISLIKE_SIM = 2
        const val F_TOPIC = 3
        const val F_EMOTION = 4
        const val F_AUTHOR = 5
        const val F_NETWORK = 6
        const val F_IN_NETWORK = 7
        const val F_VELOCITY = 8
        const val F_AGE = 9
        const val F_MEDIA = 10
        const val F_VIDEO = 11
        const val F_REPLY = 12
        const val F_REPOST = 13
        const val F_LINK = 14
        const val F_LENGTH = 15
        const val FEATURES = 16

        private const val OON_FACTOR = 0.75
        private const val IN_NETWORK_REPLY_FACTOR = 0.9
        private const val NEW_AUTHOR_FACTOR = 1.15
        private const val AUTHOR_DECAY = 0.55
        private const val AUTHOR_FLOOR = 0.2
        private const val OON_MAX_AGE_HOURS = 72
        private const val HALF_LIFE_MS = 14 * 24 * 3600_000.0

        /**
         * Before anything is learned, each model starts from a sensible guess: a rare base rate (the bias), drawn
         * toward posts like ones you engaged with and from authors you like, away from ones you rejected.
         */
        internal fun prior(a: Action): List<Double> = DoubleArray(FEATURES).also { w ->
            w[F_BIAS] = when (a) { Action.Open, Action.Dwell -> -2.0; Action.Skip -> -0.5; Action.NotInterested -> -5.0; else -> -3.5 }
            val sign = if (a.positive) 1.0 else -1.0
            w[F_LIKE_SIM] = 3.0 * sign
            w[F_DISLIKE_SIM] = -3.0 * sign
            w[F_TOPIC] = 1.0 * sign
            w[F_EMOTION] = 0.5 * sign
            w[F_AUTHOR] = 0.8 * sign
            w[F_NETWORK] = 0.3 * sign
            w[F_IN_NETWORK] = 0.5 * sign
            w[F_VELOCITY] = 0.6 * sign
            w[F_AGE] = -0.6 * sign
            w[F_REPLY] = -0.6 * sign
            if (a == Action.Media) { w[F_MEDIA] = 2.0; w[F_VIDEO] = 1.0 }
            if (a == Action.Reply) w[F_LENGTH] = 0.5
        }.toList()

        /**
         * Similarity of [v] to the closest of [set] (all L2-normalised): the mean of the three best matches, each
         * scaled by how strong that action was ([weights]) and how recent ([at], halving every two weeks).
         */
        internal fun similarity(v: FloatArray, set: List<List<Float>>, weights: List<Double>?, at: List<Long>, now: Long): Double {
            if (set.isEmpty()) return 0.0
            return set.mapIndexed { j, s ->
                var d = 0.0
                for (i in v.indices) d += v[i] * s.getOrElse(i) { 0f }
                val age = (now - (at.getOrNull(j) ?: now)).coerceAtLeast(0)
                d * (weights?.getOrNull(j) ?: 1.0).coerceAtMost(1.5) * 0.5.pow(age / HALF_LIFE_MS)
            }.sortedDescending().take(3).average()
        }

        /** Older saves lack weights and times: pad so every list lines up with its embeddings. */
        private fun aligned(s: State): State {
            fun <T> List<T>.padTo(n: Int, fill: T) = List((n - size).coerceAtLeast(0)) { fill } + this
            val now = System.currentTimeMillis()
            return s.copy(
                likedText = s.likedText.padTo(s.liked.size, ""), likedWeight = s.likedWeight.padTo(s.liked.size, 1.0), likedAt = s.likedAt.padTo(s.liked.size, now),
                dislikedText = s.dislikedText.padTo(s.disliked.size, ""), dislikedAt = s.dislikedAt.padTo(s.disliked.size, now),
            )
        }
    }
}

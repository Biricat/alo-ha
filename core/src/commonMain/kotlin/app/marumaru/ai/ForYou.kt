package app.marumaru.ai

import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.PI
import app.marumaru.platform.writeFileText
import app.marumaru.platform.readFileText
import app.marumaru.platform.filesDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.nowMillis
import app.marumaru.features.Profile
import app.marumaru.features.Servers
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Topics
import app.marumaru.model.personKey
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.time
import kotlin.time.Instant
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
 * 3. **Adjust:** repeated authors, topics and near-identical text move down; posts from outside what you follow are discounted (replies and
 *    reposts from inside a little); authors you haven't been shown get a lift.
 * 4. **Filter:** already-shown posts, duplicate reposts, extra branches of one conversation, and (while enough remain)
 *    out-of-network posts older than three days.
 *
 * Each model learns online from what you do. An action trains its own model toward yes; scrolling past trains every
 * engagement model a little toward no.
 */
class ForYou(profileKey: String?, directory: String = filesDir(), private val exploration: Double = 0.05) {
    // The old, shared foryou.json has no owner. Never attribute its history to a profile or guest.
    val scopeId = profileKey?.let { app.marumaru.platform.sha256(it.encodeToByteArray()).toHexString() } ?: "guest"

    /** What you can do with a post, each with its own model. [weight] blends its prediction into the score. */
    /**
     * [explicit]: you engaged on purpose (liked, replied, reposted, quoted, bookmarked). Only those count as liking
     * something; opening a post, its pictures or its author only says you were curious, and counts much less.
     * [kind]: how it's listed on the For you screen.
     */
    enum class Action(val weight: Double, val strength: Double, val positive: Boolean, val explicit: Boolean = false, val kind: String? = null) {
        Like(1.0, 1.0, true, true, "Liked"),
        Reply(5.0, 1.5, true, true, "Replied"),
        Repost(1.0, 1.0, true, true, "Reposted"),
        Quote(5.0, 1.5, true, true, "Quoted"),
        Bookmark(2.0, 1.2, true, true, "Bookmarked"), // bookmarks and shares: X weights share 2.1
        Open(0.3, 0.5, true, kind = "Opened"),
        Media(0.3, 0.4, true, kind = "Opened"),
        Profile(1.0, 0.6, true, kind = "Opened"),
        Dwell(0.5, 0.4, true),
        Skip(-0.3, 0.15, false), // X's "not dwelled"
        NotInterested(-20.0, 2.0, false),
    }

    /** One remembered post on the For you screen. [tone]: "positive", "negative" or "" (neutral); [index] for forgetting it. */
    data class Memory(val text: String, val kind: String, val tone: String, val index: Int)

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
        /** What you did with each remembered post ([Action.kind]), which post, and its tone. */
        val likedKind: List<String> = emptyList(),
        val likedId: List<String> = emptyList(),
        val likedTone: List<String> = emptyList(),
        val disliked: List<List<Float>> = emptyList(),
        val dislikedText: List<String> = emptyList(),
        val dislikedAt: List<Long> = emptyList(),
        val authors: Map<String, Double> = emptyMap(),
        val networks: Map<String, Double> = emptyMap(),
        val topics: Map<String, Double> = emptyMap(),
        val emotions: Map<String, Double> = emptyMap(),
        /** Things in pictures you engage with (cat, bird, mountain…), from on-device image labels. */
        val objects: Map<String, Double> = emptyMap(),
        /** Servers whose people you engage with (mastodon.social, fosstodon.org…), not just networks. */
        val servers: Map<String, Double> = emptyMap(),
        /** Your per-server nudges, -1 (less) .. 1 (more). */
        val serverBias: Map<String, Double> = emptyMap(),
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
        Fresh("Newer posts", F_AGE, -2.0),
        Topics("Topics you like", F_TOPIC, 3.0),
        Following("From your timelines", F_IN_NETWORK, 2.0),
        Popular("Popular posts", F_VELOCITY, 2.0),
        Media("Photos and videos", F_MEDIA, 1.5),
        Replies("Replies", F_REPLY, 1.5),
        Reposts("Reposts and boosts", F_REPOST, 1.5),
    }

    data class Summary(
        val liked: List<Memory>,
        val disliked: List<String>,
        val authors: List<Pair<String, Double>>,
        val networks: Map<Network, Double>,
        val knobs: Map<Knob, Double>,
        val networkBias: Map<Network, Double>,
        val updates: Int,
        val lessAuthors: List<String>,
        /** Things in pictures you like, strongest first. */
        val objects: List<Pair<String, Double>> = emptyList(),
        /** Servers you engage with, most first, with your nudge for each. */
        val servers: List<Pair<String, Double>> = emptyList(),
        val serverBias: Map<String, Double> = emptyMap(),
    )

    private val file = joinPath(directory, "foryou-$scopeId.json")
    private val codec = Json { ignoreUnknownKeys = true }
    private var state = (runCatching { codec.decodeFromString<State>(readFileText(file)) }.getOrNull() ?: State()).let(::aligned)
    private val lock = Mutex()
    /** A standard normal draw (Box–Muller), as java.util.Random.nextGaussian gives. */
    private fun gaussian(): Double = sqrt(-2.0 * ln(1.0 - kotlin.random.Random.nextDouble())) * cos(2.0 * PI * kotlin.random.Random.nextDouble())
    private val vectors = HashMap<String, FloatArray?>()


    val trainedOn get() = state.updates

    private fun embed(p: Post): FloatArray? = vectors.getOrPut(p.id) {
        val text = listOfNotNull(p.title, p.text, p.community).joinToString("\n").take(400)
        if (text.length < 8) null else Classify.embed(text)
    }.also { if (vectors.size > 4000) vectors.clear() }

    private fun features(p: Post, now: Instant, inNetwork: Boolean): DoubleArray {
        val v = embed(p)
        val ageHours = (now - p.createdAt).inWholeMinutes.coerceAtLeast(0) / 60.0
        val engagement = (p.appreciations ?: 0) + 2 * (p.forwards ?: 0) + (p.replies ?: 0)
        val nowMs = now.toEpochMilliseconds()
        return DoubleArray(FEATURES).also { x ->
            x[F_BIAS] = 1.0
            x[F_LIKE_SIM] = v?.let { similarity(it, state.liked, state.likedWeight, state.likedAt, nowMs) } ?: 0.0
            x[F_DISLIKE_SIM] = v?.let { similarity(it, state.disliked, null, state.dislikedAt, nowMs) } ?: 0.0
            x[F_TOPIC] = tanh(p.topics.sumOf { state.topics[it] ?: 0.0 } / 3)
            x[F_EMOTION] = tanh((p.emotion?.let { state.emotions[it] } ?: 0.0) / 3)
            x[F_AUTHOR] = ln(1 + (state.authors[authorKey(p)] ?: 0.0).coerceAtLeast(0.0))
            x[F_NETWORK] = ln(1 + (state.networks[p.network.name] ?: 0.0)) / 3
            x[F_OBJECT] = tanh(p.imageLabels.sumOf { state.objects[it.lowercase()] ?: 0.0 } / 3)
            x[F_SERVER] = tanh((state.servers[serverOf(p)] ?: 0.0) / 5)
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

    /** The server someone's on: their instance on the fediverse, their handle's domain on Bluesky. */
    private fun serverOf(p: Post): String = when (p.network) {
        Network.Bluesky -> p.handle.removePrefix("@").lowercase().let { h -> if (h.endsWith(".bsky.social")) "bsky.social" else h }
        Network.Nostr -> ""
        else -> p.authorDomain.ifBlank { p.host }
    }

    private fun toneOf(p: Post) = when (p.emotion) { "joy", "funny", "love" -> "positive"; "sad", "fear", "anger" -> "negative"; else -> "" }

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
            (state.networkBias[p.network.name] ?: 0.0) * 0.6 +
            (state.serverBias[serverOf(p)] ?: 0.0) * 0.6 -
            (if (authorKey(p) in state.lessAuthors) 2.0 else 0.0)

    /**
     * Orders [posts] for For you. [inNetwork] are the ids that came from your own timelines (people you follow);
     * [shownBefore] sink, so a refresh brings something new to the top.
     */
    suspend fun rank(posts: List<Post>, shownBefore: Set<String> = emptySet(), inNetwork: Set<String> = emptySet(), preceding: List<Post> = emptyList()): List<Post> = lock.withLock {
        val now = kotlin.time.Clock.System.now()
        val pool = eligible(posts, now, inNetwork)
        val known = state.shownAuthors.toHashSet()
        val scored = pool.map { p ->
            val inNet = p.id in inNetwork
            val x = features(p, now, inNet)
            var s = score(p, x)
            // Only cite a topic when removing its signal would lower this candidate's score.
            val topicHelps = x[F_TOPIC] > 0 && s > score(p, x.copyOf().also { it[F_TOPIC] = 0.0 })
            val reason = when {
                topicHelps -> app.marumaru.model.Recommendation.Topic
                inNet -> app.marumaru.model.Recommendation.Timeline
                else -> app.marumaru.model.Recommendation.Discovery
            }
            // X's adjustments: out-of-network discount (and a smaller one for replies and reposts from inside),
            // and a lift for authors you haven't been shown yet.
            s = adjust(s, when {
                !inNet && inNetwork.isNotEmpty() -> OON_FACTOR
                inNet && (p.isReply || p.repostBy != null) -> IN_NETWORK_REPLY_FACTOR
                else -> 1.0
            })
            if (authorKey(p) !in known) s = adjust(s, NEW_AUTHOR_FACTOR)
            // A little randomness explores beyond the favourites and reshuffles each refresh.
            p.copy(recommendation = reason) to s + gaussian() * exploration - if (p.id in shownBefore) 3.0 else 0.0
        }
        diversify(scored, preceding)
    }

    /** X's pre-scoring filters that make sense here: duplicate reposts, conversation branches, stale out-of-network posts. */
    private fun eligible(posts: List<Post>, now: Instant, inNetwork: Set<String>): List<Post> {
        val unique = posts.distinctBy { it.id }
            // The same post reposted by several people: keep one.
            .distinctBy { p -> if (p.repostBy != null) p.url ?: p.id else p.id }
            // One branch per conversation.
            .distinctBy { p -> p.replyRoot?.first ?: p.threadId?.takeIf { p.isReply }?.let { "${p.network}:$it" } ?: p.id }
        val fresh = unique.filter { p -> p.id in inNetwork || (now - p.createdAt).inWholeHours < OON_MAX_AGE_HOURS }
        return if (fresh.size >= 20) fresh else unique
    }

    /** Scales a score that can be negative: a factor below 1 always lowers it, above 1 always raises it. */
    private fun adjust(s: Double, f: Double) = if (s >= 0) s * f else s / f

    /**
     * Which of [posts] mean much the same as [p] (sentence embeddings, on the device), so "Not interested" can take
     * them out of For you at once instead of at the next refresh.
     */
    suspend fun alike(p: Post, posts: List<Post>, threshold: Double = 0.72): Set<String> = lock.withLock {
        val v = embed(p) ?: return@withLock emptySet()
        posts.filter { x -> x.id != p.id && embed(x)?.let { w -> v.indices.sumOf { v[it].toDouble() * w[it] } >= threshold } == true }.mapTo(HashSet()) { it.id }
    }

    /** Remembers which authors For you has shown, for the new-author lift. */
    suspend fun shown(posts: List<Post>) = lock.withLock {
        state = state.copy(shownAuthors = (state.shownAuthors + posts.map(::authorKey)).distinct().takeLast(3000))
    }

    /** One step of online learning from [a] on [p]. */
    suspend fun learn(p: Post, a: Action, inNetwork: Boolean = false) = lock.withLock {
        if (p.network == Network.Private) return@withLock
        val x = features(p, kotlin.time.Clock.System.now(), inNetwork)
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
        val now = nowMillis()
        val tone = toneOf(p)
        // Remembered as something you liked only when you engaged on purpose; opening is kept apart and counts little.
        // Opening a negative post (anger, fear, sadness) isn't taken as wanting more of them: it isn't remembered.
        val like = v != null && a.kind != null && (a.explicit || tone != "negative")
        val dislike = v != null && a == Action.NotInterested
        val memoryWeight = if (a.explicit) a.strength else 0.3
        val signed = if (a.positive) a.strength else -a.strength
        // Tone is only learned from real engagement or rejection, never from curiosity.
        val learnsTone = a.explicit || a == Action.NotInterested
        // The same post again for the same reason replaces its old entry, so nothing is listed twice.
        val again = state.likedId.indices.filter { like && state.likedId[it] == p.id && state.likedKind.getOrNull(it) == a.kind }.toSet()
        fun <T> List<T>.without() = filterIndexed { i, _ -> i !in again }
        // Older affinities fade a little with every action, so tastes can change.
        fun Map<String, Double>.bump(keys: Collection<String>, by: Double) =
            mapValues { it.value * 0.998 }.toMutableMap().also { m -> keys.forEach { k -> m[k] = (m[k] ?: 0.0) + by } }.filterValues { kotlin.math.abs(it) > 0.01 }
        state = state.copy(
            heads = heads,
            liked = if (like) (state.liked.without() + listOf(v!!)).takeLast(300) else state.liked,
            likedText = if (like) (state.likedText.without() + excerpt).takeLast(300) else state.likedText,
            likedWeight = if (like) (state.likedWeight.without() + memoryWeight).takeLast(300) else state.likedWeight,
            likedAt = if (like) (state.likedAt.without() + now).takeLast(300) else state.likedAt,
            likedKind = if (like) (state.likedKind.without() + a.kind!!).takeLast(300) else state.likedKind,
            likedId = if (like) (state.likedId.without() + p.id).takeLast(300) else state.likedId,
            likedTone = if (like) (state.likedTone.without() + tone).takeLast(300) else state.likedTone,
            disliked = if (dislike) (state.disliked + listOf(v!!)).takeLast(100) else state.disliked,
            dislikedText = if (dislike) (state.dislikedText + excerpt).takeLast(100) else state.dislikedText,
            dislikedAt = if (dislike) (state.dislikedAt + now).takeLast(100) else state.dislikedAt,
            authors = if (a == Action.Skip) state.authors else state.authors.bump(listOf(authorKey(p)), signed),
            networks = if (a.positive) state.networks + (p.network.name to (state.networks[p.network.name] ?: 0.0) + a.strength) else state.networks,
            // Topics like things in pictures: fully from real engagement, a little from opening (not negative posts).
            topics = when {
                a.explicit || a == Action.NotInterested -> state.topics.bump(p.topics, signed)
                a.kind != null && tone != "negative" -> state.topics.bump(p.topics, 0.2)
                else -> state.topics
            },
            emotions = if (!learnsTone) state.emotions else state.emotions.bump(listOfNotNull(p.emotion), signed),
            // What's in its pictures: real engagement teaches it fully, opening a little, "not interested" against it.
            objects = when {
                a.explicit || a == Action.NotInterested -> state.objects.bump(p.imageLabels.map { it.lowercase() }, signed)
                a.kind != null && tone != "negative" -> state.objects.bump(p.imageLabels.map { it.lowercase() }, 0.2)
                else -> state.objects
            },
            servers = serverOf(p).takeIf { it.isNotBlank() && a != Action.Skip }?.let { srv -> state.servers.bump(listOf(srv), if (a.explicit) signed else signed * 0.3) } ?: state.servers,
            updates = state.updates + 1,
        )
        if (state.updates % 5 == 0) save()
    }

    fun summary() = Summary(
        liked = state.likedText.indices.reversed().map { i ->
            Memory(state.likedText[i], state.likedKind.getOrNull(i) ?: "Liked", state.likedTone.getOrNull(i).orEmpty(), state.likedText.size - 1 - i)
        },
        disliked = state.dislikedText.reversed(),
        authors = state.authors.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(30).map { it.key to it.value },
        networks = state.networks.mapNotNull { (k, v) -> runCatching { Network.valueOf(k) to v }.getOrNull() }.toMap(),
        knobs = Knob.entries.associateWith { state.knobs[it.name] ?: 0.0 },
        networkBias = Network.entries.associateWith { state.networkBias[it.name] ?: 0.0 },
        updates = state.updates,
        lessAuthors = state.lessAuthors.sorted(),
        objects = state.objects.entries.filter { it.value > 0.3 }.sortedByDescending { it.value }.take(30).map { it.key to it.value },
        servers = state.servers.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(20).map { it.key to it.value },
        serverBias = state.serverBias,
    )

    /**
     * What you said in setup: topics you want [more] or [less] of start with the weight of about three likes (or
     * "not interested"s) each, so the first For you already leans that way; real use reshapes it from there.
     */
    suspend fun seed(more: Set<String>, less: Set<String>) = lock.withLock {
        state = state.copy(topics = state.topics + more.associateWith { SEED } + less.associateWith { -SEED })
        save()
    }

    suspend fun forgetObject(name: String) = lock.withLock { state = state.copy(objects = state.objects - name); save() }

    suspend fun setServerBias(server: String, v: Double) = lock.withLock { state = state.copy(serverBias = state.serverBias + (server to v.coerceIn(-1.0, 1.0))); save() }

    /** [index] counts from the newest, as [summary] lists them. */
    suspend fun forgetLiked(index: Int) = lock.withLock {
        val i = state.liked.size - 1 - index
        fun <T> List<T>.drop(i: Int) = filterIndexed { j, _ -> j != i }
        if (i in state.liked.indices) state = state.copy(
            liked = state.liked.drop(i), likedText = state.likedText.drop(i), likedWeight = state.likedWeight.drop(i), likedAt = state.likedAt.drop(i),
            likedKind = state.likedKind.drop(i), likedId = state.likedId.drop(i), likedTone = state.likedTone.drop(i),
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

    suspend fun resetKnobs() = lock.withLock {
        state = state.copy(knobs = emptyMap())
        save()
    }

    suspend fun reset() = lock.withLock {
        state = State()
        vectors.clear()
        save()
    }

    suspend fun flush() = lock.withLock { save() }

    private fun save() {
        runCatching { writeFileText(file, codec.encodeToString(state)) }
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
        const val F_OBJECT = 16
        const val F_SERVER = 17
        const val FEATURES = 18

        private const val OON_FACTOR = 0.75
        /** A topic picked in setup: about three likes' worth. */
        private const val SEED = 3.0
        private const val IN_NETWORK_REPLY_FACTOR = 0.9
        private const val NEW_AUTHOR_FACTOR = 1.15
        private const val OON_MAX_AGE_HOURS = 72
        private const val HALF_LIFE_MS = 14 * 24 * 3600_000.0

        /**
         * Before anything is learned, each model starts from a sensible guess: a rare base rate (the bias), drawn
         * toward posts like ones you engaged with and from authors you like, away from ones you rejected.
         */
        fun prior(a: Action): List<Double> = DoubleArray(FEATURES).also { w ->
            w[F_BIAS] = when (a) { Action.Open, Action.Dwell -> -2.0; Action.Skip -> -0.5; Action.NotInterested -> -5.0; else -> -3.5 }
            val sign = if (a.positive) 1.0 else -1.0
            w[F_LIKE_SIM] = 3.0 * sign
            w[F_DISLIKE_SIM] = -3.0 * sign
            w[F_TOPIC] = 1.0 * sign
            w[F_EMOTION] = 0.5 * sign
            w[F_AUTHOR] = 0.8 * sign
            w[F_NETWORK] = 0.3 * sign
            w[F_OBJECT] = 1.0 * sign
            w[F_SERVER] = 0.4 * sign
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
        fun similarity(v: FloatArray, set: List<List<Float>>, weights: List<Double>?, at: List<Long>, now: Long): Double {
            if (set.isEmpty()) return 0.0
            return set.mapIndexed { j, s ->
                var d = 0.0
                for (i in v.indices) d += v[i] * s.getOrElse(i) { 0f }
                val age = (now - (at.getOrNull(j) ?: now)).coerceAtLeast(0)
                d * (weights?.getOrNull(j) ?: 1.0).coerceAtMost(1.5) * 0.5.pow(age / HALF_LIFE_MS)
            }.sortedDescending().take(3).average()
        }

        /**
         * Older saves lack weights, times, kinds and tones: pad so every list lines up with its embeddings. Entries
         * saved before actions were told apart came from opening (weight under 1) or real engagement (1 and up);
         * they're marked so, given the light weight of an open, and the same text kept once. Models trained before
         * a feature was added get that feature's starting weight.
         */
        private fun aligned(s0: State): State {
            fun <T> List<T>.padTo(n: Int, fill: T) = List((n - size).coerceAtLeast(0)) { fill } + this
            val now = nowMillis()
            var s = s0.copy(
                likedText = s0.likedText.padTo(s0.liked.size, ""), likedWeight = s0.likedWeight.padTo(s0.liked.size, 1.0), likedAt = s0.likedAt.padTo(s0.liked.size, now),
                dislikedText = s0.dislikedText.padTo(s0.disliked.size, ""), dislikedAt = s0.dislikedAt.padTo(s0.disliked.size, now),
                heads = s0.heads.mapValues { (name, w) -> if (w.size >= FEATURES) w else w + prior(runCatching { Action.valueOf(name) }.getOrDefault(Action.Like)).drop(w.size) },
            )
            if (s.likedKind.size < s.liked.size) {
                val old = s.liked.size - s.likedKind.size
                val kinds = s.likedWeight.take(old).map { if (it < 1.0) "Opened" else "Liked" }
                s = s.copy(
                    likedKind = kinds + s.likedKind, likedId = s.likedId.padTo(s.liked.size, ""), likedTone = s.likedTone.padTo(s.liked.size, ""),
                    likedWeight = s.likedWeight.mapIndexed { i, w -> if (i < old && w < 1.0) 0.3 else w },
                )
                // The same excerpt more than once (opened, then its pictures): keep the latest.
                val keep = s.likedText.indices.filter { i -> s.likedText[i].isBlank() || s.likedText.lastIndexOf(s.likedText[i]) == i }.toSet()
                fun <T> List<T>.kept() = filterIndexed { i, _ -> i in keep }
                s = s.copy(liked = s.liked.kept(), likedText = s.likedText.kept(), likedWeight = s.likedWeight.kept(), likedAt = s.likedAt.kept(),
                    likedKind = s.likedKind.kept(), likedId = s.likedId.kept(), likedTone = s.likedTone.kept())
            }
            return s
        }
    }
}

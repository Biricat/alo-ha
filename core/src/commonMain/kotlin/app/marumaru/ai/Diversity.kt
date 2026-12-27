package app.marumaru.ai

import app.marumaru.model.Post
import app.marumaru.model.personKey

private val words = Regex("""[\p{L}\p{N}]+""")

private class Candidate(val post: Post, val score: Double) {
    val author = personKey(post.network, post.handle, post.host)
    // Bound work even for long articles. A greeting alone is too short to count as a repeat.
    val tokens = words.findAll(post.text.take(512).lowercase()).take(40).map { it.value }.toSet()
    var adjusted = score
    var repeat = false

    fun resembles(other: Candidate): Boolean {
        if (tokens.size < 5 || other.tokens.size < 5) return false
        val needed = (maxOf(tokens.size, other.tokens.size) * 4 + 4) / 5
        if (minOf(tokens.size, other.tokens.size) < needed) return false
        return tokens.count { it in other.tokens } >= needed
    }
}

/** Reorder eligible candidates only. Keep even repeated posts available in small feeds. */
internal fun diversify(scored: List<Pair<Post, Double>>, preceding: List<Post> = emptyList()): List<Post> {
    val pool = scored.map { (post, score) -> Candidate(post, score) }.toMutableList()
    val out = ArrayList<Post>(pool.size)
    fun accountFor(last: Candidate) {
        for (item in pool) {
            if (item.author == last.author) {
                // Multiplication alone barely affects near-zero scores and rewards negative ones.
                item.adjusted -= 0.45 * kotlin.math.abs(item.adjusted).coerceAtMost(2.0) + 0.25
            }
            if (!item.repeat && item.resembles(last)) item.repeat = true
        }
    }
    val recent = ArrayDeque<Candidate>()
    fun remember(item: Candidate) {
        accountFor(item)
        if (recent.size == 4) recent.removeFirst()
        recent.addLast(item)
    }
    preceding.takeLast(4).forEach { remember(Candidate(it, 0.0)) }
    // Keep the quadratic comparison bounded even for a large multi-network refresh.
    // The tail retains its adjusted order without comparing every pair of articles.
    while (pool.isNotEmpty() && out.size < 80) {
        val index = pool.indices.maxBy { i ->
            val item = pool[i]
            var score = item.adjusted
            if (item.repeat) score -= 1.5
            for (last in recent) {
                if (item.post.network == last.post.network) score -= 0.1
                if (item.post.topics.any { it in last.post.topics }) score -= 0.2
            }
            score
        }
        val next = pool.removeAt(index)
        out.add(next.post)
        remember(next)
    }
    pool.sortedByDescending { it.adjusted - if (it.repeat) 1.5 else 0.0 }.mapTo(out) { it.post }
    return out
}

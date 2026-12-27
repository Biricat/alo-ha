package app.marumaru.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import app.marumaru.model.Post
import app.marumaru.net.Job

/** Lives only as long as this Home page, account, filter and feed generation. No posts go to disk here. */
internal class FeedUpdates {
    var pending by mutableStateOf(emptyList<Post>())
        private set
    private var moving by mutableStateOf(false)
    fun scrolling(active: Boolean) { moving = active }
    suspend fun awaitIdle() {
        if (moving) snapshotFlow { moving }.first { !it }
    }

    private var quiet = 0
    private val lastHost = mutableMapOf<String, Long>()
    private val last = mutableMapOf<String, Long>()

    // Two different servers at most per pass. Even a host that usually returns repeats gets a turn.
    fun next(sources: List<Job>, timings: HostTimings, now: Long): List<Job> {
        if (pending.size >= LIMIT) return emptyList()
        fun Job.server() = timings.server(host.orEmpty())
        val ordered = sources.groupBy { it.server() }.mapNotNull { (host, jobs) ->
            if (host.isEmpty() || !timings.eligible(host) || lastHost[host]?.let { now - it in 0L until 45_000L } == true) null
            else jobs.minWith(compareBy<Job> { last[it.key] ?: Long.MIN_VALUE }
                .thenBy { timings.priority(host, it.operation) })
        }.sortedBy { timings.priority(it.server(), it.operation) }
        if (ordered.isEmpty()) return emptyList()
        val fair = ordered.drop(1).minByOrNull { lastHost[it.server()] ?: Long.MIN_VALUE }
        val selected = listOfNotNull(ordered.first(), fair)
        selected.forEach {
            last[it.key] = now
            lastHost[it.server()] = now
        }
        return selected
    }

    fun offer(
        posts: List<Post>, current: List<Post>, seen: Set<String>, ranked: Boolean,
        visible: (List<Post>) -> List<Post> = { it },
    ) {
        val existing = current.mapTo(mutableSetOf()) { it.id }
        val newest = current.maxOfOrNull { it.createdAt }
        val candidates = (pending + posts).filter {
            !it.picturesPending && it.id !in seen && existing.add(it.id) &&
                if (ranked) it.publicRecommendation() else newest == null || it.createdAt > newest
        }
        pending = visible(candidates).take(LIMIT)
    }

    fun delayAfter(found: Boolean): Long {
        quiet = if (found) 0 else (quiet + 1).coerceAtMost(3)
        return 30_000L * (1 shl quiet)
    }

    fun retain(ready: List<Post>) {
        pending = ready
    }

    fun clear() { pending = emptyList() }

    companion object { const val LIMIT = 12 }
}

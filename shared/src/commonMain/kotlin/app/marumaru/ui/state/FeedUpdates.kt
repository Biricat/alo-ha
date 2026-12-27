package app.marumaru.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import app.marumaru.model.Post
import app.marumaru.net.Job
import app.marumaru.net.Page
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Lives only as long as this Home page, account, filter and feed generation. No posts go to disk here. */
internal class FeedUpdates {
    var pending by mutableStateOf(emptyList<Post>())
        private set
    private var moving by mutableStateOf(false)
    fun scrolling(active: Boolean) { moving = active }
    suspend fun awaitIdle() {
        if (moving) snapshotFlow { moving }.first { !it }
    }

    private val quiet = mutableMapOf<String, Int>()
    private val lastHost = mutableMapOf<String, Long>()
    private val last = mutableMapOf<String, Long>()

    private fun waitFor(host: String, now: Long): Long {
        val elapsed = now - (lastHost[host] ?: return 0L)
        if (elapsed < 0L) return 0L
        val misses = quiet[host] ?: 0
        val interval = if (misses == 0) 45_000L else 30_000L * (1 shl misses)
        return (interval - elapsed).coerceAtLeast(0L)
    }

    // Two different servers at most per pass. Even a host that usually returns repeats gets a turn.
    fun next(sources: List<Job>, timings: HostTimings, now: Long): List<Job> {
        if (pending.size >= LIMIT) return emptyList()
        fun Job.server() = timings.server(host.orEmpty())
        val ordered = sources.groupBy { it.server() }.mapNotNull { (host, jobs) ->
            if (host.isEmpty() || !timings.eligible(host) || waitFor(host, now) > 0) null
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

    /** A foreground read can receive Retry-After while this check waits for a slot. */
    suspend fun readIfEligible(
        source: Job, timings: HostTimings, slots: Semaphore, active: () -> Boolean, read: suspend () -> Page,
    ): Page? = slots.withPermit {
        if (moving || pending.size >= LIMIT || !active() || source.host?.let(timings::eligible) != true) null
        else read()
    }

    fun offer(
        posts: List<Post>, current: List<Post>, seen: Set<String>, ranked: Boolean,
        visible: (List<Post>) -> List<Post> = { it },
    ): Int {
        val before = pending
        val existing = current.mapTo(mutableSetOf()) { it.id }
        val newest = current.maxOfOrNull { it.createdAt }
        val candidates = (pending + posts).filter {
            !it.picturesPending && it.id !in seen && existing.add(it.id) &&
                if (ranked) it.publicRecommendation() else newest == null || it.createdAt > newest
        }
        pending = visible(candidates).take(LIMIT)
        return pending.count { row -> before.none { it.id == row.id } }
    }

    /** Back off only the server that returned no usable updates. A sibling can stay busy. */
    fun completed(source: Job, timings: HostTimings, found: Boolean) {
        val host = timings.server(source.host ?: return)
        if (found) quiet.remove(host) else quiet[host] = ((quiet[host] ?: 0) + 1).coerceAtMost(3)
    }

    fun delayUntilNext(sources: List<Job>, timings: HostTimings, now: Long): Long =
        sources.mapNotNull { it.host }.map(timings::server).filter(timings::eligible)
            .minOfOrNull { waitFor(it, now) }?.coerceAtLeast(30_000L) ?: 60_000L

    fun retain(ready: List<Post>) {
        pending = ready
    }

    fun clear() { pending = emptyList() }

    companion object { const val LIMIT = 12 }
}

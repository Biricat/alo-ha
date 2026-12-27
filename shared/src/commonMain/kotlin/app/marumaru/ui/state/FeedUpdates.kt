package app.marumaru.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import app.marumaru.model.Post
import app.marumaru.model.Network
import app.marumaru.model.Sort
import app.marumaru.net.Job
import app.marumaru.net.Page
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Lives only as long as this Home page, account, filter and feed generation. No posts go to disk here. */
internal class FeedUpdates(private val matches: () -> Boolean = { true }) {
    private var retired = false
    fun isCurrent() = !retired && matches()

    // Switching back to the same filter later must not revive an old gesture callback.
    fun retire() {
        retired = true
        clear()
        positions.clear()
    }

    // Only this tab's current readers can advance their own timeline. Never use a post URI or
    // a boost's inner post ID as the position. Empty checks retain the last known server ID.
    private val positions = mutableMapOf<String, String>()
    fun since(source: Job, state: FeedState): String? {
        if (source.newer == null) return null
        return positions[source.key] ?: state.newest[source.key]
    }

    fun advance(source: Job, page: Page) {
        if (pending.size == LIMIT || !isCurrent() || source.newer == null) return
        page.newest?.takeIf { it.isNotBlank() }?.let { positions[source.key] = it }
    }

    // The regular classifier can fall back to originals and follows quotes. A background
    // poll can only check public previews. Leave everything else for an explicit read.
    private fun canCheck(post: Post): Boolean =
        post.network != Network.Private && post.media.all { it.preview?.let(::publicPreview) == true } &&
            (post.quoted?.let(::canCheck) != false)

    suspend fun checkPreviews(
        source: Job, page: Page, posts: List<Post>, current: () -> Boolean,
        check: suspend (Post, Int) -> Unit,
    ) {
        var checked = 0
        var complete = true
        for (post in posts) {
            if (!post.picturesPending) continue
            if (checked == 3) return
            awaitIdle()
            if (!current() || pending.size == LIMIT) return
            if (!canCheck(post)) {
                complete = false
                continue
            }
            check(post, checked++)
        }
        // Advancing past a skipped photo would lose it on the next incremental read.
        if (complete && current()) advance(source, page)
    }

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
    fun next(sources: List<Job>, timings: HostTimings, now: Long, running: Set<String> = emptySet()): List<Job> {
        if (pending.size >= LIMIT || running.size >= 2) return emptyList()
        fun Job.server() = timings.server(host.orEmpty())
        val ordered = sources.groupBy { it.server() }.mapNotNull { (host, jobs) ->
            if (host.isEmpty() || host in running || !timings.eligible(host) || waitFor(host, now) > 0) null
            else jobs.minWith(compareBy<Job> { last[it.key] ?: Long.MIN_VALUE }
                .thenBy { timings.priority(host, it.operation) })
        }.sortedBy { timings.priority(it.server(), it.operation) }
        if (ordered.isEmpty()) return emptyList()
        val fair = ordered.drop(1).minByOrNull { lastHost[it.server()] ?: Long.MIN_VALUE }
        val selected = listOfNotNull(ordered.first(), fair).take(2 - running.size)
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
        sort: Sort = Sort.Latest,
        visible: (List<Post>) -> List<Post> = { it },
    ): Int {
        val before = pending
        val existing = current.mapTo(mutableSetOf()) { it.id }
        val newest = current.maxOfOrNull { it.createdAt }
        val candidates = (pending + posts).filter {
            !it.picturesPending && it.id !in seen && existing.add(it.id) &&
                if (ranked) it.publicRecommendation() else newest == null || it.createdAt > newest
        }
        // A slower server can still supply the first row after another has filled the buffer.
        val rows = visible(candidates)
        pending = when {
            ranked -> rows
            sort == Sort.Top -> rows.sortedByDescending { it.appreciations ?: 0 }
            else -> rows.sortedByDescending { it.createdAt }
        }.take(LIMIT)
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

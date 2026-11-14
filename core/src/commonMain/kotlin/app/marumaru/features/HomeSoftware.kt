package app.marumaru

import kotlinx.coroutines.IO

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * What software each fediverse server runs, so someone from mastodon.social seen through a Misskey server is badged
 * Mastodon, not Misskey. Only for showing: actions still go through the server the post came from. Read from each
 * server's NodeInfo in the background the first time it turns up, and kept on disk.
 */
object HomeSoftware {
    private val fediverse = fediverseNetworks

    /** Server → software. Compose state, so badges update as answers come in. */
    private val known = mutableStateMapOf<String, Network>()
    /** Servers already asked this run (answered or not), so none is asked twice. */
    private val asked = SafeSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lookups = Semaphore(4)
    /** Loads what's known from the cache database, in the background. */
    fun load() {
        scope.launch {
            val saved = runCatching {
                Databases.cache.cacheQueries.cachedLike("software|%").executeAsList().mapNotNull { r -> runCatching { r.key.removePrefix("software|") to Network.valueOf(r.json) }.getOrNull() }
            }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) { saved.forEach { (h, n) -> if (h !in known) known[h] = n } }
        }
    }

    /** The network to show for someone with [handle] seen through [host] on [network]: their own server's, once known. */
    fun of(network: Network, handle: String, host: String): Network {
        val home = homeOf(network, handle, host) ?: return network
        known[home]?.let { return it }
        // Normally asked already, when the post arrived ([prepare]); this covers people shown without a post.
        ask(home)
        return network
    }

    fun of(p: Post) = of(p.network, p.handle, p.host)

    /** Starts looking up the servers of [posts]' authors as the posts arrive, before they're drawn. */
    fun prepare(posts: List<Post>) = posts.forEach { p ->
        homeOf(p.network, p.handle, p.host)?.let(::ask)
        p.quoted?.let { q -> homeOf(q.network, q.handle, q.host)?.let(::ask) }
    }

    private fun homeOf(network: Network, handle: String, host: String): String? {
        if (network !in fediverse) return null
        val home = handle.removePrefix("@").substringAfter('@', "").lowercase()
        return home.takeIf { it.isNotEmpty() && it != host.lowercase() }
    }

    private fun ask(home: String) {
        if (!asked.add(home)) return
        scope.launch {
            val n = lookups.withPermit { runCatching { CustomFeeds.software(home) }.getOrNull() } ?: return@launch
            answers[home] = n
            publishSoon()
            runCatching { Databases.cache.cacheQueries.putCached("", "software|$home", n.name, nowMillis()) }
        }
    }

    /**
     * Answers reach the screen together, once a second: each change to [known] redraws every badge on screen, and
     * hundreds of servers answer in the first minute.
     */
    private val answers = SafeMap<String, Network>()
    private var publishing: kotlinx.coroutines.Job? = null
    private val publishLock = Lock()

    private fun publishSoon() {
        publishLock.withLock { if (publishing?.isActive != true) publishing = startPublishing() }
    }

    private fun startPublishing(): kotlinx.coroutines.Job =
        scope.launch {
            delay(1_000)
            val batch = answers.keys.mapNotNull { h -> answers.remove(h)?.let { h to it } }
            if (batch.isNotEmpty()) withContext(Dispatchers.Main) { known.putAll(batch) }
        }.also { job -> job.invokeOnCompletion { if (answers.isNotEmpty()) publishSoon() } }
}

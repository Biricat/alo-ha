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
        if (network !in fediverse) return network
        val home = handle.removePrefix("@").substringAfter('@', "").lowercase()
        if (home.isEmpty() || home == host.lowercase()) return network
        known[home]?.let { return it }
        if (asked.add(home)) scope.launch {
            val n = lookups.withPermit { runCatching { CustomFeeds.software(home) }.getOrNull() } ?: return@launch
            withContext(Dispatchers.Main) { known[home] = n }
            runCatching { Databases.cache.cacheQueries.putCached("", "software|$home", n.name, nowMillis()) }
        }
        return network
    }

    fun of(p: Post) = of(p.network, p.handle, p.host)
}

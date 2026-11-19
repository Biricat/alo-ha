package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.platform.concurrentSet
import app.marumaru.platform.writeFileText
import app.marumaru.platform.readFileText
import app.marumaru.platform.joinPath
import kotlin.concurrent.Volatile
import app.marumaru.config.AppConfig
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.fediverseNetworks
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.post
import app.marumaru.net.time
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
    private val asked = concurrentSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lookups = Semaphore(AppConfig.SOFTWARE_LOOKUPS)
    @Volatile private var file: String? = null
    @Volatile private var saveQueued = false

    /** Loads what's known from [dir] and keeps saving there. */
    fun keepIn(dir: String) {
        file = joinPath(dir, "software.json")
        scope.launch {
            val saved = runCatching { json.decodeFromString<Map<String, Network>>(readFileText(file!!)) }.getOrNull() ?: return@launch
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
            saveSoon()
        }
        return network
    }

    fun of(p: Post) = of(p.network, p.handle, p.host)

    private fun saveSoon() {
        val f = file ?: return
        if (saveQueued) return
        saveQueued = true
        scope.launch {
            delay(AppConfig.SOFTWARE_SAVE_DELAY_MS)
            saveQueued = false
            val snapshot = withContext(Dispatchers.Main) { known.toMap() }
            runCatching { writeFileText(f, json.encodeToString(snapshot)) }
        }
    }
}

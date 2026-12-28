package app.marumaru.features

import app.marumaru.config.Brand
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.Network
import app.marumaru.net.delete
import app.marumaru.net.post
import app.marumaru.networks.private.NetManifest
import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.keyValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Only the fork's own server may receive a device registration, even in a multi-network app. */
object PrivatePush {
    private val changes = Mutex()
    fun enabled() = Brand.FCM && keyValues("settings").run {
        getBoolean("notifications", false) && getBoolean("privatePush", false)
    }

    fun owns(a: Account) = Brand.FCM && a.network == Network.Private && a.host == Brand.PRIVATE_SERVER

    internal fun endpoint(host: String, manifest: NetManifest): String? {
        val base = runCatching { PrivateNet.base(manifest, host) }.getOrNull() ?: return null
        if (!base.startsWith("https://$host/") || !manifest.has("notifications") || !manifest.has("push")) return null
        return "$base/me/push"
    }

    /** Re-read discovery: accounts saved before push shipped won't have the capability yet. */
    suspend fun sync(fid: String, platform: String): Boolean = withContext(Dispatchers.IO) {
        changes.withLock {
            if (!enabled()) return@withLock true
            val accounts = AccountStore().load().filter(::owns)
            if (accounts.isEmpty()) return@withLock true
            val host = Brand.PRIVATE_SERVER
            val manifest = PrivateNet.readManifest(host).second
            val url = endpoint(host, manifest) ?: return@withLock true
            PrivateNet.remember(host, manifest)
            val body = buildJsonObject { put("fid", fid); put("platform", platform) }
            accounts.map { account ->
                runCatching {
                    // Establish a cursor before delivery, including for an empty inbox.
                    InboxCheck.baseline(account)
                    if (enabled()) post(url, body, account.token)
                }.isSuccess
            }.all { it }
        }
    }

    /** Logout supplies the old account in memory. Never persist its access token in a worker. */
    suspend fun remove(account: Account? = null) = withContext(Dispatchers.IO) {
        changes.withLock {
            val accounts = account?.let { listOf(it) } ?: AccountStore().load()
            accounts.filter(::owns).forEach { a ->
                runCatching {
                    val m = PrivateNet.of(a)
                    val url = endpoint(a.host, m) ?: endpoint(a.host, PrivateNet.readManifest(a.host).second)
                    if (url != null) delete(url, a.token)
                }
            }
        }
    }
}

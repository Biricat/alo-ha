package app.marumaru

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where accounts and a waiting browser sign-in are kept, encrypted per platform (Keystore vault on Android, Keychain on iOS). */
interface AccountVault {
    fun readAccounts(): String?
    fun writeAccounts(json: String)
    var pending: String?

    /** Other secrets (AI keys) by [name], in the same secure storage; null when not saved. */
    fun readSecret(name: String): String?
    fun writeSecret(name: String, value: String?)
}

/** The signed-in accounts: one store per process, observed through [accounts]. */
class AccountStore(private val vault: AccountVault) : PendingStore {
    private val lock = Lock()
    private val list = MutableStateFlow(vault.readAccounts()?.let { runCatching { json.decodeFromString<List<Account>>(it) }.getOrNull() }.orEmpty())
    val accounts: StateFlow<List<Account>> = list

    fun secret(name: String): String? = vault.readSecret(name)
    fun setSecret(name: String, value: String?) = vault.writeSecret(name, value)

    fun save(accounts: List<Account>) = lock.withLock {
        vault.writeAccounts(json.encodeToString(accounts))
        list.value = accounts
    }

    /** Puts [a] in place of the account with its key, if that account is still signed in. */
    fun replace(a: Account) = lock.withLock {
        val now = list.value
        if (now.any { it.key == a.key }) save(now.map { if (it.key == a.key) a else it })
    }

    fun current(key: String) = list.value.firstOrNull { it.key == key }

    override var pending: PendingAuth?
        get() = vault.pending?.let { runCatching { json.decodeFromString<PendingAuth>(it) }.getOrNull() }
        set(v) { vault.pending = v?.let { json.encodeToString(it) } }
}

/** Tokens for requests: the account's current token, renewed once when it has expired. */
object Session {
    /** The process's store, set at start on each platform. Without one (tests), accounts are used as given. */
    var store: AccountStore? = null

    private val renewing = SafeMap<String, Mutex>()

    /**
     * Runs [block] with [a]'s current token. On an expiry error the token is renewed under a per-account lock (parallel
     * feeds never both renew, which would break a rotated refresh token), saved, and [block] runs once more.
     */
    suspend fun <T> withToken(a: Account, block: suspend (String) -> T): T = withToken(a, renewer(a.network), block)

    /** How [n] renews an expired token, when its tokens expire. */
    private fun renewer(n: Network): (suspend (Account) -> Account)? =
        n.client.let { c -> if (c.renews) ({ x: Account -> c.renew(x) }) else null }

    internal suspend fun <T> withToken(a: Account, renew: (suspend (Account) -> Account)?, block: suspend (String) -> T): T {
        val used = current(a)
        try {
            return block(used.token)
        } catch (e: HttpError) {
            val expired = e.code == 401 || (e.code == 400 && "Expired" in e.body)
            if (!expired || renew == null || used.refresh == null) throw e
        }
        val fresh = renewing.getOrPut(a.key) { Mutex() }.withLock {
            val latest = current(a)
            // Another request renewed it while this one waited.
            if (latest.token != used.token) latest else renew(latest).also { store?.replace(it) }
        }
        return block(fresh.token)
    }

    private fun current(a: Account) = store?.current(a.key) ?: a
}

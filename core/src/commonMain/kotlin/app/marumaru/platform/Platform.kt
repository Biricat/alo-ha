package app.marumaru

import kotlinx.coroutines.IO
import kotlinx.coroutines.async


// What each platform provides (androidMain, iosMain), and small thread-safe collections that work on both.

expect class Lock() {
    fun lock()
    fun unlock()
}

inline fun <T> Lock.withLock(block: () -> T): T {
    lock()
    try { return block() } finally { unlock() }
}

/** A map many threads can use at once. */
class SafeMap<K, V> {
    private val m = HashMap<K, V>()
    private val l = Lock()
    operator fun get(k: K): V? = l.withLock { m[k] }
    operator fun set(k: K, v: V) { l.withLock { m[k] = v } }
    operator fun contains(k: K) = l.withLock { k in m }
    fun containsKey(k: K) = contains(k)
    fun getOrPut(k: K, make: () -> V): V = l.withLock { m.getOrPut(k, make) }
    fun putIfAbsent(k: K, v: V): V? = l.withLock { m[k] ?: run { m[k] = v; null } }
    fun merge(k: K, v: V, combine: (V, V) -> V) { l.withLock { m[k] = m[k]?.let { combine(it, v) } ?: v } }
    fun remove(k: K): V? = l.withLock { m.remove(k) }
    fun clear() { l.withLock { m.clear() } }
    val size get() = l.withLock { m.size }
    val keys: Set<K> get() = l.withLock { m.keys.toSet() }
    val values: List<V> get() = l.withLock { m.values.toList() }
    fun isNotEmpty() = l.withLock { m.isNotEmpty() }
    val entries: List<Map.Entry<K, V>> get() = l.withLock { m.entries.map { (k, v) -> object : Map.Entry<K, V> { override val key = k; override val value = v } } }
    fun toMap(): Map<K, V> = l.withLock { m.toMap() }
    fun isEmpty() = size == 0
}

/** A set many threads can use at once. */
class SafeSet<T> {
    private val s = HashSet<T>()
    private val l = Lock()
    fun add(v: T) = l.withLock { s.add(v) }
    fun addAll(vs: Iterable<T>) = l.withLock { s.addAll(vs) }
    operator fun contains(v: T) = l.withLock { v in s }
    fun remove(v: T) = l.withLock { s.remove(v) }
}

/** A list many threads add to at once; reading takes a snapshot. */
class SafeList<T> : Iterable<T> {
    private val items = ArrayList<T>()
    private val l = Lock()
    fun add(v: T) = l.withLock { items.add(v) }
    operator fun plusAssign(v: T) { add(v) }
    operator fun plusAssign(vs: Iterable<T>) { l.withLock { items.addAll(vs) } }
    fun toList(): List<T> = l.withLock { items.toList() }
    override fun iterator() = toList().iterator()
    fun isEmpty() = l.withLock { items.isEmpty() }
    val size get() = l.withLock { items.size }
}

/** A map many threads can use that keeps the [max] most recently used entries. */
class SafeLru<K, V>(private val max: Int) {
    private val m = LinkedHashMap<K, V>()
    private val l = Lock()
    operator fun get(k: K): V? = l.withLock { m.remove(k)?.also { m[k] = it } }
    operator fun contains(k: K) = l.withLock { k in m }
    /** A copy, least recently used first (for saving). */
    fun snapshot(): Map<K, V> = l.withLock { LinkedHashMap(m) }
    operator fun set(k: K, v: V) {
        l.withLock {
            m.remove(k)
            m[k] = v
            if (m.size > max) m.remove(m.keys.first())
        }
    }
}

/** A value many threads read and replace. */
class SafeRef<T>(initial: T) {
    private var v = initial
    private val l = Lock()
    fun get(): T = l.withLock { v }
    fun set(value: T) { l.withLock { v = value } }
}

fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** The device's language, e.g. "en". */
expect fun deviceLanguage(): String

/** A language's name in the device's language, e.g. "ja" -> "Japanese". */
expect fun languageName(code: String): String

/** The language translations go to and lists favour; the app sets it from Settings. */
object Locales {
    @kotlin.concurrent.Volatile var target: String = deviceLanguage()
}

/** A file's text, or null when it isn't there. */
expect fun readFileText(path: String): String?
expect fun writeFileText(path: String, text: String)
expect fun joinPath(dir: String, name: String): String

expect fun secureRandom(n: Int): ByteArray
expect fun sha256(b: ByteArray): ByteArray

/** AES-256-CBC with PKCS#7 padding (Nostr's NIP-04 messages). */
expect fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray

/** Saved settings by name ("home", "settings"). */
expect fun keyValues(name: String): KeyValues

/** The app's own private folder. */
expect fun filesDir(): String

/** The app's cache folder: the system may clear it. */
expect fun cacheDir(): String

/** Deletes the file or folder (with everything in it) at [path], if there is one. */
expect fun deleteFile(path: String)

expect fun fileExists(path: String): Boolean

/** CPU time this app has used so far, in seconds (all threads): what work costs in battery. */
expect fun processCpuSeconds(): Double

/** Plugged in (or a computer without a battery): heavy background work can run without costing battery. */
expect fun charging(): Boolean

/** The battery's remaining charge in µAh where the system reports it (Android); null elsewhere. */
expect fun batteryMicroAh(): Long?

/** Moves a file or folder; false when it couldn't. */
expect fun renameFile(from: String, to: String): Boolean

/** HMAC-SHA256 (NIP-44 and HKDF). */
expect fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray

/**
 * Threads for heavy work the app does on its own (models reading posts and pictures, translation, For you ranking):
 * one per core at background priority, so the screen always gets the processor first.
 */
expect val backgroundWork: kotlinx.coroutines.CoroutineDispatcher

/**
 * One fetch per key at a time: callers asking while it runs wait for its answer instead of fetching the same thing
 * again. The fetch runs on its own, so one caller leaving doesn't fail the others.
 */
class InFlight<K, V> {
    private val running = SafeMap<K, kotlinx.coroutines.Deferred<V>>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    suspend fun run(key: K, fetch: suspend () -> V): V {
        val mine = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) { fetch() }
        val shared = running.putIfAbsent(key, mine)
        if (shared != null) { mine.cancel(); return shared.await() }
        mine.invokeOnCompletion { running.remove(key) }
        return mine.await()
    }
}

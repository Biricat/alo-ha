package app.marumaru.platform

/**
 * Thread-safe types the shared code uses. On Android they are java.util.concurrent's own classes (typealiases, so
 * nothing changes there); on iOS, plain collections behind a lock whose iteration works on a snapshot.
 */
expect class ConcurrentHashMap<K, V>() : MutableMap<K, V> {
    fun putIfAbsent(key: K, value: V): V?
}

expect class ConcurrentLinkedQueue<E>() : MutableCollection<E>

expect class AtomicReference<V>(initialValue: V) {
    fun get(): V
    fun set(newValue: V)
}

/** A set many threads add to at once. */
expect fun <T> concurrentSet(): MutableSet<T>

/** Runs [block] holding [lock]'s monitor (Android) or the one shared lock (iOS). */
expect inline fun <R> synchronized(lock: Any, block: () -> R): R

/** A map that keeps the [max] most recently used entries; safe from many threads. */
class Lru<K, V>(private val max: Int) {
    private val m = LinkedHashMap<K, V>()
    operator fun get(k: K): V? = synchronized(this) { m.remove(k)?.also { m[k] = it } }
    fun containsKey(k: K) = synchronized(this) { k in m }
    operator fun set(k: K, v: V) {
        synchronized(this) {
            m.remove(k)
            m[k] = v
            if (m.size > max) m.remove(m.keys.first())
        }
    }
    /** Like an access-ordered LinkedHashMap, finding [k] already there counts as using it. */
    fun putIfAbsent(k: K, v: V): V? = synchronized(this) { get(k) ?: run { set(k, v); null } }
    /** A copy, least recently used first (for saving). */
    fun snapshot(): Map<K, V> = synchronized(this) { LinkedHashMap(m) }
}

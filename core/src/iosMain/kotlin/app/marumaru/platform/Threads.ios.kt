package app.marumaru.platform

import platform.Foundation.NSRecursiveLock

// shortcut: one lock for all shared state, split it if a block ever does I/O (none does: they only touch memory).
@PublishedApi internal val appLock = NSRecursiveLock()

actual inline fun <R> synchronized(lock: Any, block: () -> R): R {
    appLock.lock()
    try { return block() } finally { appLock.unlock() }
}

actual class ConcurrentHashMap<K, V> actual constructor() : MutableMap<K, V> {
    private val m = HashMap<K, V>()
    override val size: Int get() = synchronized(this) { m.size }
    override fun isEmpty() = synchronized(this) { m.isEmpty() }
    override fun containsKey(key: K) = synchronized(this) { m.containsKey(key) }
    override fun containsValue(value: V) = synchronized(this) { m.containsValue(value) }
    override fun get(key: K): V? = synchronized(this) { m[key] }
    override fun put(key: K, value: V): V? = synchronized(this) { m.put(key, value) }
    override fun remove(key: K): V? = synchronized(this) { m.remove(key) }
    override fun putAll(from: Map<out K, V>) = synchronized(this) { m.putAll(from) }
    override fun clear() = synchronized(this) { m.clear() }
    actual fun putIfAbsent(key: K, value: V): V? = synchronized(this) { m[key] ?: run { m[key] = value; null } }
    // Snapshots: changing them doesn't change the map (remove through the map instead).
    override val keys: MutableSet<K> get() = synchronized(this) { m.keys.toMutableSet() }
    override val values: MutableCollection<V> get() = synchronized(this) { m.values.toMutableList() }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = synchronized(this) { HashMap(m).entries }
}

actual class ConcurrentLinkedQueue<E> actual constructor() : MutableCollection<E> {
    private val l = ArrayList<E>()
    override val size: Int get() = synchronized(this) { l.size }
    override fun isEmpty() = synchronized(this) { l.isEmpty() }
    override fun contains(element: E) = synchronized(this) { element in l }
    override fun containsAll(elements: Collection<E>) = synchronized(this) { l.containsAll(elements) }
    override fun add(element: E) = synchronized(this) { l.add(element) }
    override fun addAll(elements: Collection<E>) = synchronized(this) { l.addAll(elements) }
    override fun remove(element: E) = synchronized(this) { l.remove(element) }
    override fun removeAll(elements: Collection<E>) = synchronized(this) { l.removeAll(elements) }
    override fun retainAll(elements: Collection<E>) = synchronized(this) { l.retainAll(elements) }
    override fun clear() = synchronized(this) { l.clear() }
    /** Over a snapshot. */
    override fun iterator(): MutableIterator<E> = synchronized(this) { l.toMutableList() }.iterator()
}

actual class AtomicReference<V> actual constructor(initialValue: V) {
    private var v = initialValue
    actual fun get(): V = synchronized(this) { v }
    actual fun set(newValue: V) { synchronized(this) { v = newValue } }
}

actual fun <T> concurrentSet(): MutableSet<T> = SafeSet()

private class SafeSet<T> : AbstractMutableSet<T>() {
    private val s = HashSet<T>()
    override val size: Int get() = synchronized(this) { s.size }
    override fun add(element: T) = synchronized(this) { s.add(element) }
    override fun remove(element: T) = synchronized(this) { s.remove(element) }
    override fun contains(element: T) = synchronized(this) { element in s }
    /** Over a snapshot. */
    override fun iterator(): MutableIterator<T> = synchronized(this) { s.toMutableList() }.iterator()
}

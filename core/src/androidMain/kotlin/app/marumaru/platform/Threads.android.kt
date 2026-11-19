package app.marumaru.platform

actual typealias ConcurrentHashMap<K, V> = java.util.concurrent.ConcurrentHashMap<K, V>

actual typealias ConcurrentLinkedQueue<E> = java.util.concurrent.ConcurrentLinkedQueue<E>

actual typealias AtomicReference<V> = java.util.concurrent.atomic.AtomicReference<V>

actual fun <T> concurrentSet(): MutableSet<T> = java.util.concurrent.ConcurrentHashMap.newKeySet()

@Suppress("NOTHING_TO_INLINE")
actual inline fun <R> synchronized(lock: Any, block: () -> R): R = kotlin.synchronized(lock, block)

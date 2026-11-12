package app.marumaru

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Collects many small writes (a label or language per post) and commits them together about once a second, so a
 * scrolling feed costs one transaction rather than one per post.
 */
class Batched<T>(private val write: (List<T>) -> Unit) {
    private val pending = mutableListOf<T>()
    private val lock = Lock()
    private var queued = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun add(item: T) {
        val start = lock.withLock { pending += item; if (queued) false else { queued = true; true } }
        if (start) scope.launch {
            delay(1_000)
            val batch = lock.withLock { queued = false; pending.toList().also { pending.clear() } }
            runCatching { write(batch) }
        }
    }
}

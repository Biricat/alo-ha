package app.marumaru.ui.state

import app.marumaru.net.Job
import app.marumaru.net.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** Only overlaps the same first-page transport. Each consumer still owns its own ranking,
 * checks, pagination and error handling. All calls and bookkeeping run on the main dispatcher. */
internal class FirstPages(private val scope: CoroutineScope) {
    private data class Key(val generation: Long, val source: String, val host: String, val operation: String, val since: String?)
    private class Shared(val task: Deferred<Page>, var readers: Int = 0)
    private val requests = mutableMapOf<Key, Shared>()

    suspend fun read(generation: Long, source: Job, since: String? = null, load: suspend () -> Page): Page {
        val host = source.host ?: return load()
        val key = Key(generation, source.key, host, source.operation, since)
        val shared = requests[key]?.takeUnless { it.task.isCompleted } ?: Shared(
            scope.async(start = CoroutineStart.LAZY) { load() },
        ).also { requests[key] = it }
        shared.readers++
        try {
            return shared.task.await()
        } finally {
            if (--shared.readers == 0) {
                if (requests[key] === shared) requests.remove(key)
                shared.task.cancel()
            }
        }
    }
}

package app.marumaru.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow

/** A scheduled refresh has one completion, even if expiration races a network response. */
class InboxRefresh internal constructor(
    scope: CoroutineScope,
    private val success: () -> Unit,
    private val failure: () -> Unit,
    work: suspend () -> Unit,
) {
    private val completed = MutableStateFlow(false)
    private val job = scope.async(start = CoroutineStart.LAZY) { work() }

    init {
        job.invokeOnCompletion { error -> finish(error == null) }
    }

    private fun finish(ok: Boolean) {
        if (completed.compareAndSet(false, true)) {
            if (ok) success() else failure()
        }
    }

    fun start() { job.start() }

    fun expire() {
        job.cancel()
        // Do not wait for a blocking transport to unwind before notifying the OS.
        finish(false)
    }
}

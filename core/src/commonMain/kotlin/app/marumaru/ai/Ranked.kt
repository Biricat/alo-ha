package app.marumaru.ai

import app.marumaru.platform.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Like a semaphore with [free] places, but whoever waits with the lowest priority number gets in first (first come
 * among equals): what's on screen or next before what's further down or in another tab.
 */
class Ranked(private var free: Int) {
    private class Waiter(val priority: Int, val turn: CompletableDeferred<Unit>)

    private val lock = Any()
    private val waiting = mutableListOf<Waiter>()

    suspend fun <T> run(priority: Int, block: suspend () -> T): T {
        val me = synchronized(lock) {
            if (free > 0) { free--; null } else Waiter(priority, CompletableDeferred()).also { waiting += it }
        }
        if (me != null) try {
            me.turn.await()
        } catch (e: CancellationException) {
            // Given up while waiting: leave the queue, or pass on the turn if it had just arrived.
            if (!synchronized(lock) { waiting.remove(me) }) release()
            throw e
        }
        try { return block() } finally { release() }
    }

    private fun release() {
        val next = synchronized(lock) {
            val i = waiting.indices.minByOrNull { waiting[it].priority }
            if (i == null) { free++; null } else waiting.removeAt(i)
        }
        next?.turn?.complete(Unit)
    }
}

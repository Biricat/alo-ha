package app.marumaru

import app.marumaru.features.InboxReads
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.net.HttpError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class InboxReadsTest {
    private val a = Account(Network.Mastodon, "example.invalid", "@mira", "first")

    @Test fun onlyOverlappingReadsOfTheSameAccountAndPageShareWork() = runBlocking {
        val inbox = InboxReads { 0 }
        val gate = CompletableDeferred<Unit>()
        var requests = 0
        val one = async { inbox.fetch(a, null) { requests++; gate.await(); emptyList() } }
        val two = async { inbox.fetch(a, null) { requests++; emptyList() } }
        yield()
        inbox.fetch(a.copy(token = "next"), null) { requests++; emptyList() }
        inbox.fetch(a, "older") { requests++; emptyList() }
        gate.complete(Unit)
        one.await()
        two.await()
        assertEquals(3, requests)
        inbox.fetch(a, null) { requests++; emptyList() }
        assertEquals(4, requests)
    }

    @Test fun foregroundAndBackgroundBothReceiveTheRenewedSession() = runBlocking {
        val inbox = InboxReads { 0 }
        val gate = CompletableDeferred<Unit>()
        val sessions = mutableListOf<Account>()
        val updated = a.copy(token = "renewed")
        val one = async {
            inbox.fetch(a, null, { sessions += it }) { renew ->
                gate.await()
                renew(updated)
                emptyList()
            }
        }
        val two = async { inbox.fetch(a, null, { sessions += it }) { error("duplicate read") } }
        yield()
        gate.complete(Unit)
        one.await()
        two.await()
        assertEquals(listOf(updated, updated), sessions)
    }

    @Test fun retryAfterBlocksOnlyThisAccountUntilTheDeadline() = runBlocking {
        var now = 0L
        val inbox = InboxReads { now }
        val first = runCatching { inbox.fetch(a, null) { throw HttpError(429, "", "", "90") } }
        assertTrue(first.isFailure)
        now = 89_999L
        var requests = 0
        val throttled = runCatching { inbox.fetch(a, null) { requests++; emptyList() } }
        assertEquals(429, (throttled.exceptionOrNull() as HttpError).code)
        inbox.fetch(a.copy(handle = "@kai"), null) { requests++; emptyList() }
        now++
        inbox.fetch(a, null) { requests++; emptyList() }
        assertEquals(2, requests)
    }
}

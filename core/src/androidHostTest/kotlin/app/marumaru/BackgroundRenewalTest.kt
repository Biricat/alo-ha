package app.marumaru

import app.marumaru.features.CheckSession
import app.marumaru.features.InboxReads
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.Network
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class BackgroundRenewalTest {
    private val a = Account(Network.Bluesky, "host.invalid", "@mira", "old", "refresh")
    private val next = a.copy(token = "renewed", refresh = "rotated")
    private val b = a.copy(host = "other.invalid")
    private var disk = listOf(a, b)
    private var writes = 0
    private fun store() = AccountStore({ disk }) { accounts, _ -> disk = accounts; writes++ }

    @Test fun aRetainedReaderSeesBackgroundRenewalWithoutPolling() = runBlocking {
        var reads = 0
        val reader = AccountStore({ reads++; disk }) { _, _ -> fail("Observer wrote credentials") }
        val changes = reader.renewals()
        val current = reader.load()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { changes.first() }
        assertFalse(waiting.isCompleted)
        assertEquals(1, reads)
        CheckSession(current.first(), store()).renewed(next)
        assertEquals(listOf(next, b), withTimeout(2_000) { waiting.await() })
        assertEquals(2, reads)
        assertEquals(1, writes)
    }

    @Test fun preferencesAndRemovalBeforeCollectionPreserveTheRotatedPair() = runBlocking {
        val ui = store()
        val changes = ui.renewals()
        val foreground = ui.renewalFor(ui.load())
        CheckSession(a, store()).renewed(next)
        val preferred = next.copy(preferred = true)
        assertEquals(listOf(preferred, b), ui.prefer(a))
        assertEquals(listOf(preferred), ui.remove(b.key))
        foreground(a.copy(token = "late", refresh = "late"))
        assertEquals(listOf(preferred), ui.replace(a, a.copy(token = "stale post")))
        assertEquals(disk, withTimeout(2_000) { changes.first() })
        assertEquals(listOf(preferred), disk)
        assertEquals(3, writes)
    }

    @Test fun aDelayedRevisionReadsTheSignOutOrExplicitReplacement() = runBlocking {
        for (replacement in listOf(null, a.copy(token = "new login", refresh = "new refresh"))) {
            disk = listOf(a, b)
            val ui = store()
            val changes = ui.renewals()
            val before = ui.load()
            ui.renewalFor(before)(next)
            assertEquals(listOf(next, b), disk)
            val late = ui.renewalFor(ui.load())
            val expected = if (replacement == null) listOf(b) else listOf(b, replacement)
            if (replacement == null) ui.remove(a.key) else ui.signIn(replacement)
            late(next.copy(token = "late"))
            assertEquals(expected, withTimeout(2_000) { changes.first() })
            assertEquals(expected, disk)
        }
    }

    @Test fun renewalCannotSwitchBlueskyIdentitiesOrUndoAPreferenceChange() {
        val first = a.copy(extra = "did:plc:first")
        val second = first.copy(extra = "did:plc:second")
        disk = listOf(first)
        val ui = store()
        ui.prefer(first)
        assertEquals(listOf(next.copy(preferred = true, extra = first.extra)),
            ui.replace(first, next.copy(extra = first.extra)))
        ui.signIn(second)
        assertNull(ui.renew(first, next.copy(extra = first.extra)))
        assertNull(ui.renew(second, next.copy(extra = first.extra)))
        assertEquals(listOf(second), disk)
    }

    @Test fun anExpiredPassCannotDeliverTheResultOfABlockingCall() = runBlocking {
        val session = CheckSession(a)
        assertNull(session.attempt<String> { error("host unavailable") })
        assertEquals("ok", session.attempt { "ok" })
        var delivered = false
        val pass = async {
            session.attempt { cancel(); "late" }
            delivered = true
        }
        pass.join()
        assertTrue(pass.isCancelled)
        assertFalse(delivered)
        assertTrue(runCatching { session.attempt<Unit> { throw CancellationException() } }.exceptionOrNull() is CancellationException)
    }

    @Test fun blockingLookupCannotStartAnotherRequestAfterCancellation() = runBlocking {
        val session = CheckSession(a, store())
        var writesAfterExpiry = 0
        val job = async {
            val guard = session.requestGuard()
            guard()
            cancel()
            guard()
            writesAfterExpiry++
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, writesAfterExpiry)
    }

    @Test fun aRequestGuardTracksRenewalButRejectsSignOutAndReplacement() = runBlocking {
        val saved = mutableListOf<Account>()
        val session = CheckSession(a, store()) { saved += it }
        val guard = session.requestGuard()
        guard()
        session.renewed(next)
        guard()
        assertEquals(listOf(next), saved)
        disk = listOf(b)
        assertTrue(runCatching { guard() }.isFailure)
        disk = listOf(a, b)
        assertTrue(runCatching { guard() }.isFailure)
        assertTrue(runCatching { session.renewed(next.copy(token = "another")) }.isFailure)
        assertEquals(listOf(next), saved)
    }

    @Test fun lateRenewalCannotUndoRemovalOrReplaceANewerSignIn() = runBlocking {
        for (replacement in listOf(listOf(b), listOf(a.copy(token = "signed in again")), listOf(a.copy(refresh = "new")))) {
            disk = listOf(a, b)
            val session = CheckSession(a, store())
            val response = CompletableDeferred<Account>()
            val read = async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { session.renewed(response.await()) }
            }
            store().save(replacement, commit = true)
            val before = writes
            response.complete(next)
            assertTrue(read.await().isFailure)
            assertFalse(session.current())
            assertEquals(replacement, disk)
            assertEquals(before, writes)
        }
    }

    @Test fun onlyCredentialsChangeAndTheNextGuardCallUsesTheRotatedPair() {
        val guard = CheckSession(a, store())
        val preferred = a.copy(preferred = true, extra = "updated metadata")
        val added = b.copy(handle = "@other")
        store().save(listOf(added, preferred))
        guard.renewed(next)
        val expected = preferred.copy(token = next.token, refresh = next.refresh)
        assertEquals(listOf(added, expected), disk)
        assertEquals(expected, guard.account)
        val rotatedAgain = expected.copy(token = "second", refresh = "second refresh")
        guard.renewed(rotatedAgain)
        assertEquals(listOf(added, rotatedAgain), disk)
        assertTrue(guard.current())
        assertNull(store().renew(a, next))
        assertNull(store().renew(b, next))
        assertEquals(3, writes)
    }

    @Test fun sharedInboxReadWritesOneRenewalAcrossStores() = runBlocking {
        val inbox = InboxReads { 0 }
        val first = CheckSession(a, store())
        val second = CheckSession(a, store())
        val gate = CompletableDeferred<Unit>()
        val owner = async(start = CoroutineStart.UNDISPATCHED) {
            inbox.fetch(a, null, first::renewed) { renew ->
                gate.await()
                renew(next)
                emptyList()
            }
        }
        val joined = async(start = CoroutineStart.UNDISPATCHED) {
            inbox.fetch(a, null, second::renewed) { error("duplicate read") }
        }
        gate.complete(Unit)
        owner.await()
        joined.await()
        assertEquals(next, first.account)
        assertEquals(next, second.account)
        assertEquals(listOf(next, b), disk)
        assertEquals(1, writes)
    }
}

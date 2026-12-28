package app.marumaru

import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Showcase
import app.marumaru.ui.screens.GroupSearch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupSearchTest {
    private val sources = listOf(Network.Lemmy, Network.Friendica)
    private val filter = FilterSpec()
    private val address = "waves@example.invalid"
    private val group = Showcase(Network.Friendica, "group", "group1", "island.invalid", "Island", "", null, "club@island.invalid")
    private val community = Showcase(Network.Lemmy, "community", "42", "server.invalid", "Waves", "", null, address, locked = true)

    @Test fun directMatchesAreImmediateAndKeepTheirPositionWhenTheDirectoryReplies() = runBlocking {
        val search = GroupSearch(" !$address ", sources)
        assertEquals(address, search.results(filter).single().name)
        val release = CompletableDeferred<Unit>()
        val slow = launch(start = CoroutineStart.UNDISPATCHED) {
            search.load(Network.Lemmy) { _, _ -> release.await(); listOf(community) }
        }
        search.load(Network.Friendica) { _, _ -> listOf(group, group) }
        assertEquals(listOf(address, group.name), search.results(filter).map { it.name })
        assertEquals(setOf(Network.Lemmy), search.pending)
        release.complete(Unit)
        slow.join()
        assertEquals(listOf(community, group), search.results(filter))
        assertEquals(listOf(group), search.results(filter.copy(blockedDomains = setOf("example.invalid"))))
        assertTrue(GroupSearch(address, listOf(Network.Friendica)).results(filter).isEmpty())
    }

    @Test fun retryOnlyFailedSearchAndDistinguishEmptySuccess() = runBlocking {
        val search = GroupSearch("waves", sources)
        search.load(Network.Friendica) { _, _ -> listOf(group) }
        search.load(Network.Lemmy) { _, _ -> error("offline") }
        assertEquals(setOf(Network.Lemmy), search.failed)
        assertTrue(search.pending.isEmpty())
        search.retry(Network.Lemmy)
        assertEquals(setOf(Network.Lemmy), search.pending)
        search.load(Network.Lemmy) { _, _ -> emptyList() }
        assertTrue(search.pending.isEmpty() && search.failed.isEmpty())
        assertEquals(listOf(group), search.results(filter))
    }

    @Test fun editingOrClosingCancelsTheOldQueryWithoutReportingFailure() = runBlocking {
        val old = GroupSearch("old", sources)
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            old.load(Network.Lemmy) { _, _ -> kotlinx.coroutines.awaitCancellation() }
        }
        val next = GroupSearch("new", sources)
        job.cancelAndJoin()
        assertTrue(old.failed.isEmpty())
        assertTrue(next.results(filter).isEmpty())
        assertTrue(GroupSearch(" ", sources).pending.isEmpty())
    }
}

package app.marumaru

import app.marumaru.model.Network
import app.marumaru.ui.state.HostTimings
import app.marumaru.ui.state.RESERVE_HOST_BYTES
import app.marumaru.ui.state.reserveHosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReserveHostsTest {
    private val timings = HostTimings(clock = { 1_000L })

    @Test fun coldPassSharesThreeRequestsAcrossAllDirectories() {
        val providers = listOf(
            Network.Mastodon to List(100) { "m$it.example" },
            Network.Misskey to listOf("notes.example", "other.example"),
            Network.Pixelfed to listOf("photos.example"),
            Network.Friendica to listOf("friends.example"),
        )
        val hosts = reserveHosts(providers, timings)
        assertEquals(listOf(
            Network.Mastodon to "m0.example",
            Network.Misskey to "notes.example",
            Network.Pixelfed to "photos.example",
        ), hosts)
        assertEquals(1_572_864L, RESERVE_HOST_BYTES * hosts.size)
    }

    @Test fun duplicateAliasesAndCoolingHostsDoNotUseAnotherProvidersTurn() {
        timings.record("busy.example", 1, 0, failed = true)
        val providers = listOf(
            Network.Mastodon to listOf("One.example.:443", "two.example"),
            Network.Misskey to listOf("one.example", "BUSY.example:443", "", "notes.example"),
            Network.Pixelfed to listOf("notes.example.", "one.example:8443"),
        )
        assertEquals(listOf(
            Network.Mastodon to "One.example.:443",
            Network.Misskey to "notes.example",
            Network.Pixelfed to "one.example:8443",
        ), reserveHosts(providers, timings))
    }

    @Test fun timingOrderIsGlobalAndRotationSamplesEveryRemainingAuthority() {
        val providers = listOf(
            Network.Mastodon to listOf("a", "b", "c"),
            Network.Misskey to listOf("d", "e", "f"),
        )
        timings.record("a", 4, 0, returned = 20)
        timings.record("c", 60, 4)
        timings.record("f:443", 30, 4)
        timings.record("b", 1, 8, operation = "public")
        val visited = mutableSetOf<String>()
        repeat(4) {
            val chosen = reserveHosts(providers, timings)
            assertEquals(3, chosen.size)
            assertEquals(listOf(Network.Misskey to "f", Network.Mastodon to "c"), chosen.take(2))
            visited += chosen.last().second
        }
        assertEquals(setOf("a", "b", "d", "e"), visited)
    }

    @Test fun emptyPrivateAndInvalidProvidersCannotFillTheBudget() {
        assertTrue(reserveHosts(emptyList(), timings).isEmpty())
        val providers = listOf(
            Network.Misskey to emptyList<String>(),
            Network.Private to listOf("members.example"),
            Network.Mastodon to listOf("user@server", "https://server", "ok.example", "ok.example:443"),
        )
        assertEquals(listOf(Network.Mastodon to "ok.example"), reserveHosts(providers, timings))
    }
}

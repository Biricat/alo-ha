package app.marumaru

import app.marumaru.model.Network
import app.marumaru.ui.state.DiscoverSearch
import org.junit.Assert.*
import org.junit.Test

class DiscoverSearchTest {
    @Test fun preserveTheSelectedChipOnEditsIncludingAll() {
        val first = DiscoverSearch().submit("dogs", null)
        val mastodon = first.select(Network.Mastodon).submit("puppies", null)
        assertEquals(Network.Mastodon, mastodon.network)
        val all = DiscoverSearch().submit("dogs", Network.Lemmy).select(null).submit("puppies", Network.Lemmy)
        assertNull(all.network)
        val cleared = mastodon.clear()
        assertFalse(cleared.active)
        assertNull(cleared.submit("dogs", null).network)
        assertEquals(Network.Lemmy, all.clear().submit("cats", Network.Lemmy).network)
    }

    @Test fun eachExplicitSubmitGetsOneNewAttemptWithoutChangingTheText() {
        val failed = DiscoverSearch().submit(" cats ", Network.Pixelfed)
        val retry = failed.submit("cats", Network.Pixelfed)
        assertEquals(failed.copy(attempt = failed.attempt + 1), retry)
        assertEquals(retry, retry.select(retry.network))
    }

    @Test fun returningToTheSameTextAndScopeRejectsAnOlderPage() {
        val first = DiscoverSearch().submit("A", Network.Mastodon)
        val second = first.submit("B", Network.Mastodon)
        assertNotEquals(first, second)
        assertNotEquals(first, second.submit("A", Network.Mastodon))
        assertNotEquals(first, first.select(null).select(Network.Mastodon))
        assertNotEquals(first, first.clear().submit("A", Network.Mastodon))
    }
}

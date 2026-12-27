package app.marumaru

import app.marumaru.model.Network
import app.marumaru.ui.state.PollingPlan
import app.marumaru.ui.state.pollingPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollingPlanTest {
    @Test fun noWorkWithoutAnAccountOrFeature() {
        assertEquals(PollingPlan(false, false), pollingPlan(emptyList(), true, true))
        assertEquals(PollingPlan(false, false), pollingPlan(Network.entries, false, false))
    }

    @Test fun localFilteringNeedsNoModerationWorker() {
        val accounts = listOf(Network.Mastodon, Network.Private)
        assertEquals(PollingPlan(false, false), pollingPlan(accounts, false, true))
        assertEquals(PollingPlan(true, false), pollingPlan(accounts, true, true))
    }

    @Test fun moderationSurvivesTurningOffNotifications() {
        for (network in listOf(Network.Bluesky, Network.PeerTube)) {
            val accounts = listOf(Network.Private, network)
            assertTrue(pollingPlan(accounts, false, true).guardOnly)
            assertFalse(pollingPlan(accounts, false, false).guardOnly)
        }
    }

    @Test fun combinedChecksShareOneScheduledJobRegardlessOfAccountCount() {
        for (accounts in listOf(listOf(Network.Bluesky), Network.entries)) {
            val plan = pollingPlan(accounts, true, true)
            assertTrue(plan.inbox)
            assertTrue(plan.guard)
            assertFalse(plan.guardOnly)
        }
    }
}

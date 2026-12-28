package app.marumaru

import app.marumaru.config.ClientPolicy
import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientPolicyTest {
    private val post = Post("1", Network.Mastodon, "Nina", "@nina@example.org", null, Epoch, "A review")

    @Test fun publicIosConnectsExistingAccountsAndHidesMarkedContent() {
        val policy = ClientPolicy(ios = true, publicNetworks = true)
        assertFalse(policy.accountCreation)
        assertFalse(policy.sensitiveContent)
        assertTrue(policy.hides(post.copy(nsfw = true)))
        assertTrue(policy.hides(post.copy(nudity = true)))
        assertTrue(policy.hides(post.copy(topics = setOf("art", "adult"))))
        assertTrue(policy.hides(post.copy(media = listOf(Media("photo", null, null, sensitive = true)))))
        assertFalse(policy.hides(post.copy(cw = "Movie spoilers")))
    }

    @Test fun androidAndPrivateOnlyAppsKeepTheirRegistrationAndContentSettings() {
        for (policy in listOf(ClientPolicy(false, true), ClientPolicy(false, false), ClientPolicy(true, false))) {
            assertTrue(policy.accountCreation)
            assertTrue(policy.sensitiveContent)
            assertFalse(policy.hides(post.copy(nsfw = true)))
        }
    }
}

package app.marumaru

import app.marumaru.features.Limits
import app.marumaru.features.Social
import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LimitsTest {
    private fun account(n: Network, host: String = "example.social") = Account(n, host, "token", "@me")

    @Test fun countsWhatPeopleSee() {
        assertEquals(5, Limits.length("hello", Network.Bluesky))
        assertEquals(0, Limits.length("", Network.Mastodon))
    }

    @Test fun mastodonCountsLinksAndMentionsItsOwnWay() {
        val text = "@kim@friends.example see https://example.com/a/very/long/address/that/goes/on/and/on."
        assertEquals("@kim see ".length + 23 + 1, Limits.length(text, Network.Mastodon))
        assertEquals(text.length, Limits.length(text, Network.Misskey))
        assertEquals(7, Limits.length("abc", Network.Mastodon, cw = "warn"))
        assertEquals(3, Limits.length("abc", Network.Bluesky, cw = "warn"))
        assertEquals("me@example.com".length, Limits.length("me@example.com", Network.Mastodon))
    }

    @Test fun knowsWhenItsTooLong() {
        assertFalse(Limits.over(account(Network.Bluesky), "a".repeat(300)))
        assertTrue(Limits.over(account(Network.Bluesky), "a".repeat(301)))
        assertNull(Limits.of(account(Network.Nostr)))
        assertFalse(Limits.over(account(Network.Nostr), "a".repeat(50_000)))
    }

    @Test fun repliesPreferTheAccountThatBroughtThePost() {
        val one = account(Network.Private, "friends.example").copy(handle = "@one", token = "1")
        val two = one.copy(handle = "@two", token = "2")
        val elsewhere = one.copy(host = "other.example")
        val post = Post("p", Network.Private, "a", "@a", null, Epoch, "hi", host = "friends.example")
        val all = listOf(one, two, elsewhere, account(Network.Mastodon))
        assertEquals(one, Social.accountFor(post, all))
        assertEquals(two, Social.accountFor(post.copy(via = two.key), all))
        assertEquals(listOf(two, one), Social.repliers(post.copy(via = two.key), all))
    }
}

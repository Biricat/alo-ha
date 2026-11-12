package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CapabilitiesTest {
    private fun acct(n: Network) = Account(n, "example.social", "@me", token = "t")

    @Test fun publishRulesComeFromEachNetwork() {
        assertEquals("Pixelfed needs a photo", Social.blocker(acct(Network.Pixelfed), Draft("hi")))
        assertNull(Social.blocker(acct(Network.Pixelfed), Draft("hi", images = listOf(ImageAttachment(ByteArray(1), "")))))
        assertEquals("Lemmy needs a title and community", Social.blocker(acct(Network.Lemmy), Draft("hi")))
        assertNull(Social.blocker(acct(Network.Lemmy), Draft("hi", title = "T", community = "c@x")))
        assertNull(Social.blocker(acct(Network.Mastodon), Draft("hi", poll = DraftPoll(listOf("a", "b")))))
        assertEquals("Lemmy doesn't support polls", Social.blocker(acct(Network.Lemmy), Draft("hi", poll = DraftPoll(listOf("a", "b")))))
        assertEquals("Too long for Mastodon", Social.blocker(acct(Network.Mastodon), Draft("x".repeat(501))))
        assertNull(Social.blocker(acct(Network.Friendica), Draft("x".repeat(501))))
    }

    @Test fun capabilitiesMatchWhatEachNetworkHas() {
        assertEquals(true, Social.threadable(Network.Mastodon))
        assertEquals(false, Social.threadable(Network.Pixelfed))
        assertEquals(true, PostActions.canBookmark(Network.Lemmy))
        assertEquals(false, AccountTools.hasFollowRequests(Network.Lemmy))
        assertEquals(500, Social.charLimit(Network.Pixelfed))
    }
}

class LinksTest {
    @Test fun postLinksAreRecognisedByEachNetwork() {
        assertEquals(true, Links.isPostLink("https://mastodon.social/@Gargron/112345678901234567"))
        assertEquals(true, Links.isPostLink("https://pixelfed.social/p/dansup/123456789"))
        assertEquals(true, Links.isPostLink("https://lemmy.world/post/12345"))
        assertEquals(true, Links.isPostLink("https://misskey.io/notes/9abcdef123"))
        assertEquals(false, Links.isPostLink("https://example.com/blog/post"))
        assertEquals(Links.Target.PostAt("https://lemmy.world/post/12345"), Links.parse("https://lemmy.world/post/12345"))
    }

    @Test fun federationComesFromTheClients() {
        assertEquals(true, Network.Lemmy in fediverseNetworks)
        assertEquals(true, Network.Mastodon in fediverseNetworks)
        assertEquals(false, Network.Bluesky in fediverseNetworks)
        assertEquals(listOf(Network.Mastodon, Network.Misskey, Network.Pixelfed, Network.Friendica), Discover.fediverse)
    }
}

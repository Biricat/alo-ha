package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.config.Has
import app.marumaru.features.Browse
import app.marumaru.features.CustomFeeds
import app.marumaru.features.CustomSource
import app.marumaru.features.Links
import app.marumaru.features.Messages
import app.marumaru.features.Sources
import app.marumaru.model.Network
import app.marumaru.model.networks
import app.marumaru.model.publicNetworks
import app.marumaru.networks.private.PrivateNet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Holds whatever a fork puts in brand/app.properties; the pretend forks in .github/workflows/android.yml run it too. */
class ForkTest {
    @Test fun thereIsSomewhereToSignIn() = assertTrue(networks.isNotEmpty())

    @Test fun onlyTheAppsNetworksAreAsked() {
        assertEquals(publicNetworks.map { it.label }, Sources.all(emptyList()).map { it.first })
        val parts = CustomFeeds.perNetwork(CustomSource(CustomSource.Kind.Tag, "birds")).flatMap { it.networks }
        assertEquals(publicNetworks, parts)
    }

    @Test fun linksToOtherNetworksGoToTheBrowser() {
        mapOf(
            Network.Bluesky to listOf("https://bsky.app/profile/a.example/post/3k", "https://bsky.app/profile/a.example", "https://bsky.app/hashtag/birds"),
            Network.Mastodon to listOf("https://m.example/@a/123456"),
            Network.Pixelfed to listOf("https://p.example/p/a/123456"),
            Network.Misskey to listOf("https://mk.example/notes/abc123"),
            Network.Lemmy to listOf("https://l.example/post/12", "https://l.example/u/a"),
        ).forEach { (n, urls) -> urls.forEach { assertEquals(n in publicNetworks, Links.parse(it) != null, it) } }
        listOf("https://m.example/@a", "https://m.example/tags/birds").forEach { assertEquals(Has.fediverse, Links.parse(it) != null, it) }
    }

    @Test fun featuresThatNeedPublicNetworksGoWithoutThem() {
        if (publicNetworks.isEmpty()) assertTrue(!Has.discover && !Has.forYou && !Has.customFeeds && !Has.deviceFollows && !Has.messages && !Has.fediverse)
        assertTrue(!Messages.supported(Network.Private))
        assertEquals(Brand.DISCOVER && publicNetworks.isNotEmpty(), Has.discover)
    }

    @Test fun chosenServersAreUsedUntilSomeonePicksAnother() {
        Brand.servers.forEach { (n, host) -> assertEquals(host, Browse.host(Network.valueOf(n))) }
    }

    @Test fun onlyTheAppsOwnPrivateNetworkWhenOthersAreOff() {
        assertEquals(Brand.PRIVATE_NETWORKS, PrivateNet.canAdd("https://someone-elses.example/join?code=1"))
        if (Brand.PRIVATE_SERVER.isNotEmpty()) assertTrue(PrivateNet.canAdd("https://${Brand.PRIVATE_SERVER}/join?code=1"))
        // Refused before anything is sent.
        if (!Brand.PRIVATE_NETWORKS) assertFailsWith<IllegalStateException> { PrivateNet.discover("someone-elses.example") }
    }
}

package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Network names are stored in accounts, links, For you, custom feeds and the server-software cache. Renaming one
 * loses saved data, so these names are frozen. New networks are added after them.
 */
class SavedNamesTest {
    private val frozen = listOf(
        "Bluesky", "Mastodon", "Misskey", "Pixelfed", "Lemmy", "PeerTube", "Nostr", "Friendica", "Hubzilla", "Loops", "Private", "Matrix",
    )

    @Test fun networkNamesNeverChange() = assertEquals(frozen, Network.entries.map { it.name }.take(frozen.size))

    @Test fun networkNamesStoreAsThemselves() = frozen.forEach {
        assertEquals("\"$it\"", kotlinx.serialization.json.Json.encodeToString(Network.valueOf(it)))
    }
}

/** Every network whose client is written must be in the registry, or its calls fall through to nothing. */
class ClientsTest {
    @Test fun portedNetworksAreRegistered() {
        listOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Lemmy, Network.Bluesky, Network.Misskey, Network.PeerTube, Network.Loops, Network.Hubzilla, Network.Nostr, Network.Private, Network.Matrix).forEach {
            kotlin.test.assertNotNull(it.client, "$it has no client in Clients.kt")
        }
    }
}

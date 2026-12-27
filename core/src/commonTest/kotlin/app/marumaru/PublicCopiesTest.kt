package app.marumaru

import app.marumaru.features.ProfileLinks
import app.marumaru.features.publicCopies
import app.marumaru.model.*
import app.marumaru.networks.mastodon.publicStatusUri
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PublicCopiesTest {
    private val url = "https://origin.example/@lia/123"
    private val first = Post("one", Network.Mastodon, "Lia", "@lia", null, Epoch, "Morning", url = url, host = "origin.example", publicUri = url)
    private val relay = first.copy(id = "two", network = Network.Misskey, host = "other.example", handle = "@lia@origin.example")
    private val linked = first.copy(id = "three", network = Network.Bluesky, host = "bsky.app", handle = "@lia.example",
        url = "https://bsky.app/profile/lia.example/post/345", publicUri = "at://did:plc:lia/app.bsky.feed.post/345",
        text = "Morning\nCross-posted from $url")

    @Test fun keepsOriginalRoutesAndUsesFirstVisibleSource() {
        val result = publicCopies(listOf(relay, first), ProfileLinks())
        assertEquals(listOf(relay), result.rows)
        assertEquals(listOf(relay, first), result.sources[relay.id])
    }

    @Test fun crossPostNeedsLinkAndVerifiedAuthor() {
        val profiles = ProfileLinks().observed(Person(Network.Bluesky, "did:plc:lia", "Lia", "@lia.example", null, "bsky.app", "https://origin.example/@lia"))
            .observed(Person(Network.Mastodon, "42", "Lia", "@lia", null, "origin.example", "https://bsky.app/profile/lia.example"))
        assertEquals(2, publicCopies(listOf(first, linked), ProfileLinks()).rows.size)
        assertEquals(2, publicCopies(listOf(first, linked.copy(text = first.text)), profiles).rows.size)
        assertEquals(listOf(linked, first), publicCopies(listOf(linked, first), profiles).sources[linked.id])
    }

    @Test fun preserveOriginalDestinationsAndUngroupWhenEvidenceChanges() {
        val masto = Person(Network.Mastodon, "42", "Lia", "@lia", null, "origin.example", "https://bsky.app/profile/lia.example")
        val sky = Person(Network.Bluesky, "did:plc:lia", "Lia", "@lia.example", null, "bsky.app", "https://origin.example/@lia")
        val profiles = ProfileLinks().observed(masto).observed(sky)
        val home = first.copy(authorId = masto.id, via = "home-account", nativeId = "123")
        val remote = linked.copy(authorId = sky.id, via = "other-account", nativeId = "345")
        val posts = listOf(home, remote)
        val grouped = publicCopies(posts, profiles)
        assertEquals(listOf(home), grouped.rows)
        assertEquals(posts, grouped.sources.getValue(home.id))
        assertEquals(posts, publicCopies(posts, profiles.observed(sky.copy(bio = ""))).rows)
        assertEquals(2, publicCopies(listOf(home, remote.copy(authorId = "did:plc:other")), profiles).rows.size)
        assertEquals(2, publicCopies(listOf(home, remote.copy(visibility = "private")), profiles).rows.size)
    }

    @Test fun keepUnconfirmedAndRestrictedPostsSeparate() {
        listOf(relay.copy(handle = "@someone"), relay.copy(quoted = first), relay.copy(publicUri = null),
            relay.copy(visibility = "followers"), relay.copy(visibility = "unlisted"), relay.copy(handle = "@"),
            relay.copy(network = Network.Private), relay.copy(covered = true), relay.copy(cw = "Warning")
        ).forEach { assertEquals(2, publicCopies(listOf(first, it), ProfileLinks()).rows.size) }
        fun status(visibility: String) = publicStatusUri(Json.parseToJsonElement(
            """{"id":"123","uri":"$url","visibility":"$visibility","content":"Morning","account":{"acct":"lia"}}"""
        ))
        assertEquals(url, status("public"))
        listOf("direct", "private", "unlisted", "").forEach { assertNull(status(it)) }
    }
}

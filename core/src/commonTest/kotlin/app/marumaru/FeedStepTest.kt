package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.features.CustomFeed
import app.marumaru.features.CustomFeeds
import app.marumaru.features.CustomSource
import app.marumaru.features.FeedStep
import app.marumaru.features.Servers
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.publicNetworks
import app.marumaru.net.time
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class FeedStepTest {
    private fun post(handle: String, text: String = "cat") = Post("$handle:$text", Network.Mastodon, "a", handle, null, Epoch, text)
    private val cats = CustomSource(CustomSource.Kind.Keyword, "cat, kitten")
    private val bob = CustomSource(CustomSource.Kind.Person, "@bob@bad.social")

    @Test fun leaveOutOnlyActsOnWhatsAbove() {
        val f = CustomFeed("1", "x", listOf(
            FeedStep(FeedStep.Type.Bring, cats),
            FeedStep(FeedStep.Type.Leave, field = FeedStep.Field.Servers, values = listOf("bad.social")),
            FeedStep(FeedStep.Type.Bring, bob),
        ))
        assertFalse(f.keeps(cats, post("@x@bad.social")))
        assertTrue(f.keeps(cats, post("@x@sub.good.social")))
        // Brought in below the Leave out step, so it stays.
        assertTrue(f.keeps(bob, post("@bob@bad.social")))
        assertEquals(listOf("cat", "kitten"), cats.words)
    }

    @Test fun oldFeedsBecomeSteps() {
        val old = CustomFeed("1", "x", oldSources = listOf(cats), skipServers = listOf("bad.social"), replies = false, languages = setOf("en")).migrated()
        assertEquals(listOf(FeedStep.Type.Bring, FeedStep.Type.Leave, FeedStep.Type.Leave, FeedStep.Type.Keep), old.steps.map { it.type })
        assertEquals(listOf(cats), old.sources)
    }

    @Test fun commaListReadsAsOneEntry() {
        val r = CustomSource.readings("cat, kitten, kitty")
        assertEquals(CustomSource.Kind.Keyword, r.first().kind)
        assertEquals(listOf("cat", "kitten", "kitty"), r.first().words)
    }

    @Test fun remoteFriendicaServersAreAskedForKeywordsButNotTags() {
        val tag = CustomSource(CustomSource.Kind.Tag, "cats", networks = setOf(Network.Friendica))
        val keyword = tag.copy(kind = CustomSource.Kind.Keyword)
        val feed = CustomFeed("1", "Cats", listOf(tag, keyword).map { FeedStep(FeedStep.Type.Bring, it) })
        val enabled = publicNetworks.filter { it == Network.Friendica }
        assertEquals(enabled, CustomFeeds.perNetwork(tag).flatMap { it.networks })
        assertTrue(CustomFeeds.everyServerOf(feed, tag).isEmpty())
        assertEquals(enabled, CustomFeeds.everyServerOf(feed, keyword))
    }

    @Test fun aHashtagIsAskedOfEachNetworkOnItsOwn() {
        val tag = app.marumaru.features.CustomSource(app.marumaru.features.CustomSource.Kind.Tag, "nature, birds")
        val parts = app.marumaru.features.CustomFeeds.perNetwork(tag)
        kotlin.test.assertEquals(app.marumaru.model.publicNetworks.map { setOf(it) }, parts.map { it.networks })
        val some = app.marumaru.model.publicNetworks.take(2).toSet()
        kotlin.test.assertEquals(some, app.marumaru.features.CustomFeeds.perNetwork(tag.copy(networks = some)).flatMap { it.networks }.toSet())
        // Chosen servers stay one request, as do people and communities.
        kotlin.test.assertEquals(1, app.marumaru.features.CustomFeeds.perNetwork(tag.copy(servers = listOf("a.example"))).size)
        kotlin.test.assertEquals(1, app.marumaru.features.CustomFeeds.perNetwork(app.marumaru.features.CustomSource(app.marumaru.features.CustomSource.Kind.Person, "@a@b.example")).size)
    }
}

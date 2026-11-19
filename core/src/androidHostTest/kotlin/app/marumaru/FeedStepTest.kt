package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.features.CustomFeed
import app.marumaru.features.CustomSource
import app.marumaru.features.FeedStep
import app.marumaru.features.Servers
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.net.post
import app.marumaru.net.time
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}

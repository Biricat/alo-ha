package app.marumaru

import app.marumaru.ai.ForYou
import app.marumaru.ai.ForYou.Knob
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Recommendation
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RankingTest {
    @get:Rule val files = TemporaryFolder()
    private fun open(key: String?) = ForYou(key, files.root.path, exploration = 0.0)
    private val now = Clock.System.now()
    private val fresh = Post("1", Network.Mastodon, "A", "@a", null, now, "Hi")
    private val art = fresh.copy(id = "2", handle = "@b", createdAt = now - 20.hours, topics = setOf("art"))
    private val posts = listOf(fresh, art)

    @Test fun tunesOnlyTheSelectedProfileAndKeepsItsLearnedTopics() = runBlocking {
        val model = open("one")
        model.seed(setOf("art"), emptySet())
        suspend fun first() = open("one").rank(posts).first().id
        assertEquals("2", first())
        model.setKnob(Knob.Fresh, 1.0)
        assertEquals("1", first())
        model.resetKnobs()
        assertEquals("2", first())
        model.setKnob(Knob.Topics, -1.0)
        assertEquals("1", first())
        open("two").setKnob(Knob.Topics, 1.0)
        model.resetKnobs()
        assertEquals("2", first())
        assertEquals(1.0, open("two").summary().knobs.getValue(Knob.Topics), 0.0)
        assertEquals(listOf("1", "2"), posts.map { it.id })
        assertTrue(open(null).summary().knobs.values.all { it == 0.0 })
    }

    @Test fun reasonsComeFromThisRankAndNeverNameAnotherProfile() = runBlocking {
        val one = open("one")
        one.seed(setOf("art"), emptySet())
        val followed = fresh.copy(id = "3", handle = "@c")
        val reasons = one.rank(posts + followed, inNetwork = setOf("3")).associate { it.id to it.recommendation }
        assertEquals(Recommendation.Topic, reasons["2"])
        assertEquals(Recommendation.Discovery, reasons["1"])
        assertEquals(Recommendation.Timeline, reasons["3"])
        assertEquals(Recommendation.Discovery, open("two").rank(listOf(art)).single().recommendation)
        assertNull(art.recommendation)
    }
}

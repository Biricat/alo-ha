package app.marumaru

import app.marumaru.ai.diversify
import app.marumaru.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class DiversityTest {
    private fun post(i: Int, author: String, topic: String, text: String = "Story $i") =
        Post("$i", Network.Mastodon, author, "@$author", null, Instant.fromEpochSeconds(1), text, topics = setOf(topic))

    @Test fun mixedFirstPageKeepsEveryEligiblePost() {
        // The old 20% author floor gave all twenty posts 0.30 or more, above every alternative.
        val repeated = (1..20).map { post(it, "news", "sports") to 1.5 }
        val others = (21..39).map { post(it, "person$it", "topic$it") to 0.24 }
        val ranked = diversify(repeated + others)
        assertEquals(19, ranked.take(20).distinctBy { it.handle }.size)
        assertEquals(19, ranked.take(20).distinctBy { it.topics }.size)
        assertEquals((1..39).map { "$it" }.toSet(), ranked.map { it.id }.toSet())
    }

    @Test fun similarWordsAndRepeatedTopicsWaitAcrossPageBoundaries() {
        val a = post(1, "a", "travel", "Take the scenic route through the valley")
        val b = post(2, "b", "art", "Take the scenic route through the valley!")
        val c = post(3, "c", "travel")
        val d = post(4, "d", "music")
        assertEquals(listOf(d, c, b), diversify(listOf(b to 0.4, c to 0.2, d to 0.1), listOf(a)))
    }

    @Test fun largePagesKeepTheirTail() {
        val input = (1..150).map { post(it, "person$it", "topic$it") to -it.toDouble() }
        assertEquals(input.map { it.first.id }, diversify(input).map { it.id })
    }

    @Test fun tinyFeedsKeepRepeatsAndRespectHiddenAuthors() {
        val small = listOf(post(1, "a", "art"), post(2, "a", "art"), post(3, "b", "art"))
        val hidden = FilterSpec(hiddenPeople = setOf(personKey(Network.Mastodon, "@b")))
        assertEquals(listOf("1", "2"), diversify(small.filtered(hidden).map { it to -0.1 }).map { it.id })
        assertEquals(emptyList(), diversify(emptyList()))
    }
}

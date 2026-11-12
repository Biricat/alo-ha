package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForYouMathTest {
    @Test fun similarityIsMeanOfTopThree() {
        val v = floatArrayOf(1f, 0f)
        val set = listOf(listOf(1f, 0f), listOf(0.5f, 0f), listOf(0f, 1f), listOf(0.9f, 0f))
        val now = 1_000_000_000_000L
        assertEquals((1.0 + 0.9 + 0.5) / 3, ForYou.similarity(v, set, null, emptyList(), now), 1e-6)
        assertEquals(0.0, ForYou.similarity(v, emptyList(), null, emptyList(), now), 0.0)
    }

    @Test fun olderAndWeakerEngagementCountsLess() {
        val v = floatArrayOf(1f, 0f)
        val now = 1_000_000_000_000L
        val twoWeeks = 14L * 24 * 3600_000
        // A match from two weeks ago counts half.
        assertEquals(0.5, ForYou.similarity(v, listOf(listOf(1f, 0f)), null, listOf(now - twoWeeks), now), 1e-6)
        // A weak action (an open, 0.5) counts less than a like.
        assertEquals(0.5, ForYou.similarity(v, listOf(listOf(1f, 0f)), listOf(0.5), listOf(now), now), 1e-6)
    }

    @Test fun startingGuessesFavourRepliesLessThanOpens() {
        // Before learning, an open is far likelier than a reply, and engagement models lean toward familiar content.
        assertTrue(ForYou.prior(ForYou.Action.Open)[ForYou.F_BIAS] > ForYou.prior(ForYou.Action.Reply)[ForYou.F_BIAS])
        assertTrue(ForYou.prior(ForYou.Action.Like)[ForYou.F_LIKE_SIM] > 0 && ForYou.prior(ForYou.Action.NotInterested)[ForYou.F_LIKE_SIM] < 0)
    }
}

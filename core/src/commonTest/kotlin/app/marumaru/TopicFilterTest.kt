package app.marumaru

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Filters in plain words: close in meaning, the model is asked and its answer kept; far away, nothing is asked. */
class TopicFilterTest {
    /** Words as vectors: texts sharing words are close. */
    private class Words : Classify.Engine {
        override fun embed(text: String) = FloatArray(64).also { v -> text.lowercase().split(Regex("\\W+")).filter { it.length > 2 }.forEach { v[(it.hashCode() and 0x7fffffff) % 64] += 1f } }
        override suspend fun picture(url: String): Classify.Picture? = null
        override fun heads() = ""
    }

    private class Judge : Understand.Model {
        var asked = 0
        override val name = "judge"
        override fun ready() = true
        override suspend fun answer(instructions: String, prompt: String, maxWords: Int): String { asked++; return if ("bitcoin" in prompt.lowercase()) "Yes." else "No" }
    }

    private fun post(id: String, text: String) = Post(id, Network.Mastodon, "A", "@a", null, Epoch, text, host = "x.social")

    @Test fun modelDecidesCloseOnes() = runTest {
        Classify.install(Words())
        val judge = Judge()
        Understand.only(judge)
        Classify.filters = setOf("crypto hype bitcoin price")
        Classify.judgeAll("tf1", "Hype about the bitcoin price going to the moon, crypto promotion")
        Classify.judgeAll("tf2", "A cat knocked coffee onto a keyboard during a meeting, a funny personal story")
        assertTrue(Classify.hiddenBy(post("tf1", "to the moon"), Classify.filters))
        assertFalse(Classify.hiddenBy(post("tf2", "my cat"), Classify.filters))
        assertTrue(judge.asked == 1, "only the close post is asked: ${judge.asked}")
    }
}

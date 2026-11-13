package app.marumaru

import kotlinx.coroutines.test.runTest
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Filters in plain words, through the embedding model: posts close in meaning to a filter are hidden, others not. */
class TopicFilterTest {
    /** Words as unit vectors: texts sharing words are close. */
    private fun words(text: String) = FloatArray(64).also { v ->
        text.lowercase().split(Regex("\\W+")).filter { it.length > 2 }.forEach { v[(it.hashCode() and 0x7fffffff) % 64] += 1f }
        val n = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        if (n > 0) for (i in v.indices) v[i] /= n
    }

    private class Engine(val f: (String) -> FloatArray) : Classify.Engine {
        override fun embed(text: String) = f(text)
        override suspend fun picture(url: String): Classify.Picture? = null
        /** Heads the right size (64) that never name a topic or an emotion. */
        override fun heads(): String {
            val zeros = List(64) { "0.0" }.joinToString(",", "[", "]")
            return """{"center":$zeros,"topics":{"none":$zeros},"emotion":{"names":["neutral"],"w1":${List(64) { "[0.0]" }.joinToString(",", "[", "]")},"b1":[0.0],"w2":[[0.0]],"b2":[0.0]}}"""
        }
    }

    private inner class Embedder : Understand.Embedder {
        var read = 0
        override val name = "words"
        override fun ready() = true
        override suspend fun embed(texts: List<String>, query: Boolean): List<FloatArray> { read += texts.size; return texts.map(::words) }
    }

    private fun post(id: String, text: String) = Post(id, Network.Mastodon, "A", "@a", null, Epoch, text, host = "x.social")

    @Test fun hidesByMeaning() = runTest {
        Classify.install(Engine(::words))
        val e = Embedder()
        Understand.only(e)
        Classify.filters = setOf("crypto hype bitcoin price")
        val hype = post("tf1", "Bitcoin price to the moon, crypto hype everywhere")
        val cat = post("tf2", "my cat knocked coffee onto the keyboard")
        Classify.tag(listOf(hype, cat), images = false)
        assertTrue(e.read >= 2, "posts were read by the embedder")
        assertTrue(Classify.hiddenBy(hype, Classify.filters))
        assertFalse(Classify.hiddenBy(cat, Classify.filters))
    }
}

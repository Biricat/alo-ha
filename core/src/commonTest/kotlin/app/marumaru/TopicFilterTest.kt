package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

/** Topic and emotion chips hide posts labelled with them, as in 0.3.2. */
class TopicFilterTest {
    private fun p(id: String, topics: Set<String> = emptySet(), emotion: String? = null) =
        Post(id, Network.Mastodon, id, "@$id@x.org", null, Epoch, "hi", host = "x.org", topics = topics, emotion = emotion)

    @Test fun hidesPostsByTopicAndEmotion() {
        val f = FilterSpec(hiddenTopics = setOf("crypto"), hiddenEmotions = setOf("anger"))
        val kept = listOf(p("a", topics = setOf("crypto", "tech")), p("b", emotion = "anger"), p("c", topics = setOf("tech"), emotion = "joy")).filtered(f, keepOrder = true)
        assertEquals(listOf("c"), kept.map { it.id })
    }
}

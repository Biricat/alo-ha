package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

class UnderstandTest {
    @Test fun readsTitleWarningTextAndQuote() {
        val quoted = Post("q", Network.Mastodon, "B", "@b", null, Epoch, "the quoted words", host = "x.social")
        val p = Post("1", Network.Mastodon, "A", "@a", null, Epoch, "the post", host = "x.social", title = "A title", cw = "spoilers", quoted = quoted)
        assertEquals("A title\nspoilers\nthe post\nthe quoted words", Understand.textOf(p))
    }
}

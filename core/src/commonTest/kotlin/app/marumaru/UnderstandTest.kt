package app.marumaru

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnderstandTest {
    private class Fake : Understand.Model {
        var seen = ""
        override val name = "fake"
        override fun ready() = true
        override suspend fun answer(instructions: String, prompt: String, maxWords: Int): String {
            seen = prompt
            return "Description: \"A nurse's first-hand account of ICU understaffing,\n angry, calling for policy change.\""
        }
    }

    private fun post(text: String) = Post("1", Network.Mastodon, "Ann", "@ann", null, Epoch, text, host = "x.social")

    @Test fun describesWithPicturesAndTidiesTheAnswer() = runTest {
        val m = Fake()
        Understand.only(m)
        val about = Understand.about(post("Third double shift this week, we can't keep doing this"), listOf("hospital", "nurse"))
        assertEquals("A nurse's first-hand account of ICU understaffing, angry, calling for policy change.", about)
        assertTrue("Its pictures show: hospital, nurse" in m.seen && m.seen.trimEnd().endsWith("Write only the description."))
        assertNull(Understand.about(post("ok"), emptyList()))
    }
}

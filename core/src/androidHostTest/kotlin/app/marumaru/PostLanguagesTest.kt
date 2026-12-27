package app.marumaru

import app.marumaru.features.Lang
import app.marumaru.features.PostLanguages
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import org.junit.Assert.*
import org.junit.Test

class PostLanguagesTest {
    private val post = Post("p", Network.Mastodon, "Lan", "@lan", null, Epoch, "Wave #sea")
    private var scans = 0
    private val guesses = mutableListOf<String>()
    private val checks = PostLanguages(2, { scans++; Lang.wordsOf(it) }) {
        guesses += it
        if ("Wave" in it) "en" else null
    }

    @Test fun aTaggedRowReusesTheScanEvenForAnotherCopyOrAnUnknownLanguage() {
        assertEquals("en", checks.detect(post))
        assertTrue(checks.hasWords(post))
        assertEquals("en", checks.detect(post.copy(id = "new", lang = "pt")))
        val edited = post.copy(text = "Luz")
        assertNull(checks.detect(edited))
        assertNull(checks.detect(edited))
        assertEquals(2, scans)
        assertEquals(listOf("Wave", "Luz"), guesses)
    }

    @Test fun aTitleChangeAndEvictionBothRequireNewChecks() {
        checks.detect(post)
        checks.detect(post.copy(title = "Today"))
        checks.detect(post.copy(title = "Tomorrow"))
        checks.detect(post)
        assertEquals(4, guesses.size)
        assertEquals("Today\nWave", guesses[1])
        assertEquals("Tomorrow\nWave", guesses[2])
    }

    @Test fun wordChecksDoNotPretendToKnowTheLanguage() {
        assertFalse(checks.hasWords(post.copy(text = "#sea @lan https://example.org")))
        val short = post.copy(text = "Hi")
        assertTrue(checks.hasWords(short))
        assertNull(checks.detect(short))
        assertTrue(checks.hasWords(post))
        assertEquals("en", checks.detect(post))
        assertEquals(listOf("Wave"), guesses)
    }

    @Test fun failuresCanRetry() {
        var first = true
        val retry = PostLanguages(1, { it }) {
            if (first) { first = false; error("Unavailable") }
            "en"
        }
        assertTrue(runCatching { retry.detect(post) }.isFailure)
        assertEquals("en", retry.detect(post))
    }
}

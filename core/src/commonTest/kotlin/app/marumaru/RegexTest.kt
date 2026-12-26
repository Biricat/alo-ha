package app.marumaru

import app.marumaru.text.literalCodePoints
import kotlin.test.Test
import kotlin.test.assertEquals

/** Emoji ranges written as \x{…} work the same on Android (Java regex) and iOS (Kotlin/Native regex). */
class RegexTest {
    private val emoji = Regex(literalCodePoints("""(?:[\p{So}\p{Sk}\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{1F1E6}-\x{1F1FF}][\x{FE0F}\x{200D}\x{1F3FB}-\x{1F3FF}\x{E0020}-\x{E007F}]*)+"""))

    @Test fun emojiStayWhole() {
        assertEquals(listOf("🐱", "👍🏽", "🇯🇵", "❤️"), emoji.findAll("cat 🐱 ok 👍🏽 in 🇯🇵 with ❤️").map { it.value }.toList())
        assertEquals("👨‍👩‍👧", emoji.find("family 👨‍👩‍👧")?.value)
    }
}

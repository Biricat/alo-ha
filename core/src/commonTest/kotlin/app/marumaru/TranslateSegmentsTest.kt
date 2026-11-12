package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

class TranslateSegmentsTest {
    @Test fun protectsEmojiTagsMentionsLinksAndCustomEmoji() {
        val text = "可愛い😺👍🏽 #猫 @mia@misskey.io :blobcat: https://ex.com/a ですね"
        val segs = Lang.segments(text)
        assertEquals(text, segs.joinToString("") { it.first })
        val kept = segs.filterNot { it.second }.map { it.first }
        assertEquals(listOf("😺👍🏽", "#猫", "@mia@misskey.io", ":blobcat:", "https://ex.com/a"), kept)
        assertEquals(listOf("可愛い", " ", " ", " ", " ", " ですね"), segs.filter { it.second }.map { it.first })
    }
}

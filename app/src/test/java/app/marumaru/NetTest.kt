package app.marumaru

import java.net.URLEncoder
import org.junit.Assert.assertEquals
import org.junit.Test

class NetTest {
    @Test fun encodesExactlyLikeJava() {
        val samples = listOf("", "hello world", "a+b=c&d", "café ☕", "日本語 #tag", "@user@host.social", "~!*'();:@&=+$,/?#[]", "100%", "line\nbreak", "🐱🐶")
        samples.forEach { assertEquals(it, URLEncoder.encode(it, "UTF-8"), enc(it)) }
    }

    @Test fun htmlAsTextForIos() {
        assertEquals("Hello world\nNext & last", htmlText("<p>Hello <b>world</b></p><p>Next &amp; last</p>"))
        assertEquals("a\nb", htmlText("a<br/>b"))
        assertEquals("é 😀 'q'", htmlText("&#233; &#x1F600; &#39;q&apos;"))
    }

    @Test fun countsCharactersLikeBreakIterator() {
        val samples = listOf("hello", "café", "cafe\u0301", "👍🏽", "👨‍👩‍👧‍👦", "🇯🇵🇺🇸", "❤️", "日本語", "a\u0308b", "🏳️‍🌈 ok", "")
        samples.forEach { t ->
            val it = java.text.BreakIterator.getCharacterInstance().apply { setText(t) }
            var n = 0
            while (it.next() != java.text.BreakIterator.DONE) n++
            assertEquals(t, n, graphemeCount(t))
        }
    }
}

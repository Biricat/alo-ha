package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

class HtmlReaderTest {
    /** Records links and styles as markers so the structure can be checked. */
    private class Marks : RichSink {
        val sb = StringBuilder()
        override fun append(text: String) { sb.append(text) }
        override fun styled(mark: Mark, body: RichSink.() -> Unit) { sb.append("[${mark.name}:"); body(); sb.append("]") }
        override fun link(url: String, body: RichSink.() -> Unit) { sb.append("{$url "); body(); sb.append("}") }
    }

    private fun read(html: String) = Marks().apply { html(html) }.sb.toString().trimEnd()

    @Test fun mastodonPost() = assertEquals(
        "Hello {https://x.social/@bob @bob}, see [Bold:this] &\nnext line\n\nSecond paragraph",
        read("""<p>Hello <span class="h-card"><a href="https://x.social/@bob" class="u-url mention">@<span>bob</span></a></span>, see <strong>this</strong> &amp;<br>next line</p><p>Second   paragraph</p>"""),
    )

    @Test fun listsQuotesAndCode() = assertEquals(
        "•  one\n•  two\n\n[Quote:quoted]\n\n[Code:a  b\n c]",
        read("<ul><li>one</li><li>two</li></ul><blockquote>quoted</blockquote><pre>a  b\n c</pre>"),
    )

    @Test fun brokenMarkupStillReads() = assertEquals("a < b [Italic:c]", read("a &lt; b <i>c"))
}

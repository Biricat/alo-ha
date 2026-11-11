package app.marumaru

import org.junit.Assert.assertEquals
import org.junit.Test

class HubzillaTest {
    @Test fun bbcodeBecomesHtmlAndMedia() {
        val (html, media) = Hubzilla.bbcode("[b]Hi[/b] <x> & [url=https://a.b]link[/url]\n[img]https://p.q/1.jpg[/img][quote]said[/quote]")
        assertEquals("<b>Hi</b> &lt;x&gt; &amp; <a href=\"https://a.b\">link</a><br><blockquote>said</blockquote>", html)
        assertEquals(listOf("https://p.q/1.jpg"), media.map { it.url })
    }

    @Test fun listsAndVideos() {
        val (html, media) = Hubzilla.bbcode("[list][*]one[*]two[/list][video]https://v.w/a.mp4[/video]")
        assertEquals("<ul><li>one<li>two</ul>", html)
        assertEquals(true, media.single().video)
    }

    @Test fun atomEntriesFromFriendica() {
        val xml = """<feed><entry xmlns:a="x"><author><uri>https://f.de/profile/a</uri><name>A &amp; B</name></author>
            <id>https://f.de/objects/1</id><content type="html">&lt;p&gt;hi&lt;/p&gt;</content><published>2026-08-22T19:41:29Z</published>
            <thr:in-reply-to ref="https://f.de/objects/0" href="x"/></entry><entry><id>https://f.de/objects/2</id><content type="html">top</content></entry></feed>"""
        val e = Ap.atomEntries(xml)
        assertEquals(listOf("https://f.de/objects/1", "https://f.de/objects/2"), e.map { it.id })
        assertEquals("<p>hi</p>", e[0].content)
        assertEquals("A & B", e[0].name)
        assertEquals("https://f.de/objects/0", e[0].inReplyTo)
        assertEquals(null, e[1].inReplyTo)
    }
}

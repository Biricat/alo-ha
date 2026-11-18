package app.marumaru

import app.marumaru.net.HttpError
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.networks.activitypub.Ap
import app.marumaru.networks.hubzilla.Hubzilla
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

    @Test fun atomEntriesFromHubzilla() {
        val xml = """<feed><entry><author><id>https://h.de/channel/a</id><name>a</name><uri>https://h.de/channel/a</uri><poco:displayName>Ann</poco:displayName></author>
            <zot:owner><id>https://h.de/channel/forum</id></zot:owner><content type="html">x</content><id>X-ZOT:https://h.de/item/1</id></entry></feed>"""
        val e = Ap.atomEntries(xml).single()
        assertEquals("https://h.de/item/1", e.id)
        assertEquals("Ann", e.name)
        assertEquals("https://h.de/channel/a", e.author)
    }

    @Test fun friendlyErrors() {
        assertEquals("The server answered with something Hiroba can't read.", runCatching { json.parseToJsonElement("<!DOCTYPE html >") }.exceptionOrNull()!!.friendly)
        assertEquals("This isn't there anymore.", HttpError(404, "", "HTTP 404").friendly)
        assertEquals("Only members can read this.", IllegalStateException("Only members can read this.").friendly)
        assertEquals("Something went wrong.", NullPointerException("x").friendly)
    }
}

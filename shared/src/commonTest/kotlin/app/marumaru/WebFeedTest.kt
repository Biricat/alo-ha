package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class WebFeedTest {
    @Test fun readsRss() {
        val f = Web.parseFeed("""<?xml version="1.0"?><rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel>
            <title>A &amp; B blog</title><link>https://ab.example/</link>
            <item><title>First &amp; best</title><link>https://ab.example/1</link><pubDate>Tue, 10 Jun 2025 04:00:00 GMT</pubDate>
              <description>short</description><content:encoded><![CDATA[<p>Hello <b>world</b></p><img src="https://ab.example/i.png">]]></content:encoded></item>
            <item><title>Second</title><guid>https://ab.example/2</guid><pubDate>Wed, 11 Jun 2025 06:30:00 +0200</pubDate>
              <enclosure url="https://ab.example/e.jpg" type="image/jpeg"/></item>
            </channel></rss>""")
        assertEquals("A & B blog", f.title)
        assertEquals("https://ab.example/", f.site)
        assertEquals(listOf("First & best", "Second"), f.items.map { it.title })
        assertEquals("<p>Hello <b>world</b></p><img src=\"https://ab.example/i.png\">", f.items[0].html)
        assertEquals("https://ab.example/i.png", f.items[0].image)
        assertEquals(Instant.parse("2025-06-10T04:00:00Z"), f.items[0].at)
        assertEquals("https://ab.example/2", f.items[1].link)
        assertEquals("https://ab.example/e.jpg", f.items[1].image)
        assertEquals(Instant.parse("2025-06-11T04:30:00Z"), f.items[1].at)
    }

    @Test fun readsAtom() {
        val f = Web.parseFeed("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Atom site</title>
            <link rel="self" href="https://x.example/feed"/><link href="https://x.example/"/>
            <entry><title type="html">Hi</title><link rel="alternate" href="https://x.example/a"/><updated>2025-01-02T03:04:05Z</updated>
              <content type="html">&lt;p&gt;Body&lt;/p&gt;</content></entry></feed>""")
        assertEquals("Atom site", f.title)
        assertEquals("https://x.example/", f.site)
        assertEquals("https://x.example/a", f.items.single().link)
        assertEquals("<p>Body</p>", f.items.single().html)
        assertEquals(Instant.parse("2025-01-02T03:04:05Z"), f.items.single().at)
    }

    @Test fun resolvesRelativeLinks() {
        assertEquals("https://a.example/img/x.png", Web.resolve("https://a.example/post/1", "/img/x.png"))
        assertEquals("https://cdn.example/y.png", Web.resolve("https://a.example/post/1", "//cdn.example/y.png"))
        assertEquals("https://b.example/z", Web.resolve("https://a.example/", "https://b.example/z"))
    }
}

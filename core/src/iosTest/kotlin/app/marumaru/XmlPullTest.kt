package app.marumaru

import app.marumaru.platform.XmlPull
import app.marumaru.platform.xmlPull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The iOS tokenizer gives the events Android's XmlPullParser gives (Android's needs a device, so it's tested here only). */
class XmlPullTest {
    private val rss = """<?xml version="1.0"?><!-- c --><rss><channel><title>Cats &amp; dogs</title>
        <item><title><![CDATA[A <b>bold</b> one]]></title><link>https://x.org/1</link>
        <enclosure url="https://x.org/1.jpg" type="image/jpeg"/><dc:date>2025-06-10</dc:date>
        <description>&lt;p&gt;Hi&#x1F431;&lt;/p&gt;</description></item></channel></rss>"""

    @Test fun readsAFeed() {
        val p = xmlPull(rss)
        val seen = mutableListOf<String>()
        var e = p.eventType
        while (e != XmlPull.END_DOCUMENT) {
            if (e == XmlPull.START_TAG) when (p.name) {
                "title", "link", "dc:date", "description" -> seen += "${p.name}=${p.nextText()}"
                "enclosure" -> seen += "img=${p.getAttributeValue(null, "url")}"
            }
            if (e == XmlPull.END_TAG && p.name == "item") seen += "/item"
            e = p.next()
        }
        assertEquals(listOf("title=Cats & dogs", "title=A <b>bold</b> one", "link=https://x.org/1", "img=https://x.org/1.jpg",
            "dc:date=2025-06-10", "description=<p>Hi🐱</p>", "/item"), seen)
    }

    @Test fun nextTextFailsOnChildElements() {
        val p = xmlPull("<content><div>x</div></content>")
        p.next()
        assertTrue(runCatching { p.nextText() }.isFailure)
    }
}

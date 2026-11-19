package app.marumaru

import app.marumaru.platform.aesCbc
import app.marumaru.platform.base64Decode
import app.marumaru.platform.base64Encode
import app.marumaru.platform.oneDecimal
import app.marumaru.platform.parseUrl
import app.marumaru.platform.scriptCounts
import app.marumaru.platform.sha256
import app.marumaru.platform.urlDecode
import app.marumaru.platform.urlEncode
import app.marumaru.platform.urlHost
import app.marumaru.platform.urlResolve
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** The seams give the same answers on every platform (Java's own encoders are the reference). */
class PlatformTest {
    @Test fun urlEncodingLikeJava() {
        assertEquals("a+b%26c%3Dd%2F%C3%A9*-._~", urlEncode("a b&c=d/é*-._~").replace("%7E", "~"))
        assertEquals("a b&c=d/é", urlDecode("a+b%26c%3Dd%2F%C3%A9"))
        assertEquals("#猫", urlDecode(urlEncode("#猫")))
    }
    @Test fun base64() {
        assertEquals("aGk6dGhlcmU=", base64Encode("hi:there".encodeToByteArray()))
        assertContentEquals("hi:there".encodeToByteArray(), base64Decode("aGk6\ndGhl cmU="))
    }
    @Test fun links() {
        assertEquals("mastodon.social", urlHost("https://mastodon.social/@a/1"))
        assertEquals("https://x.org/a/c.png", urlResolve("https://x.org/a/b.html", "c.png"))
        assertEquals("https://y.org/z", urlResolve("https://x.org/a/b.html", "https://y.org/z"))
        val u = parseUrl("https://media.tenor.com/abc/cat-dance.gif?hh=280&ww=498")!!
        assertEquals("media.tenor.com", u.host)
        assertEquals("/abc/cat-dance.gif", u.encodedPath)
        assertEquals("498", u.queryParameter("ww"))
        assertEquals("abc", parseUrl("https://x.org/auth?code=abc&state=s")!!.queryParameter("code"))
    }
    @Test fun numbers() {
        assertEquals(true, oneDecimal(1.25f).let { it == "1.2" || it == "1.3" || it == "1,2" || it == "1,3" })
    }
    @Test fun scripts() {
        val c = scriptCounts("ねこ猫カ")
        assertEquals(2, c["hiragana"]); assertEquals(1, c["han"]); assertEquals(1, c["katakana"])
        assertEquals(3, scriptCounts("Кот!")["cyrillic"])
    }
    @Test fun crypto() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256("abc".encodeToByteArray()).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') })
        val key = ByteArray(32) { it.toByte() }; val iv = ByteArray(16) { (it * 3).toByte() }
        val sealed = aesCbc(true, key, iv, "hello nostr".encodeToByteArray())
        assertEquals(16, sealed.size)
        assertEquals("hello nostr", aesCbc(false, key, iv, sealed).decodeToString())
    }
}

package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.features.Links
import app.marumaru.features.Sources
import app.marumaru.net.Request
import app.marumaru.net.RequestBody
import app.marumaru.net.sameHttpsOrigin
import org.junit.Assert.*
import org.junit.Test

class LinkSafetyTest {
    @Test fun incompleteLinksAreIgnoredByTheRenderer() {
        listOf(
            "https://en.wikipedia.org/wiki/100%",
            "https://bsky.app/hashtag/%zz",
            "https://example.social/tags/%",
            "${Brand.SCHEME}://user/x",
            "${Brand.SCHEME}://user/x/y",
        ).forEach { assertNull(Links.parse(it)) }
        assertEquals(Links.Target.Tag("sea air"), Links.parse("${Brand.SCHEME}://tag/sea%20air"))
    }

    @Test fun externalActionsNeedConsentAndUnsafeSchemesStayClosed() {
        for (address in listOf("https://example.org", "http://example.org", "mailto:test@example.org"))
            assertEquals(Links.External.Open, Links.external(address))
        for (address in listOf("tel:123", "myapp://something"))
            assertEquals(Links.External.Confirm, Links.external(address))
        for (address in listOf("file:///sample", "data:,test", "javascript:void(0)", "${Brand.SCHEME}://auth", " https://example.org"))
            assertEquals(Links.External.Block, Links.external(address))
    }

    @Test fun aCursorCanOnlyStayAtTheSameSecureOrigin() {
        val start = "https://social.example/feed"
        assertTrue(sameHttpsOrigin(start, "https://SOCIAL.example:443/next?page=2"))
        for (address in listOf("http://social.example/next", "https://elsewhere.example", "https://social.example:8443/next",
            "https://social.example@other.example", "https://social.example.example", "/next", ""))
            assertFalse(sameHttpsOrigin(start, address))
    }

    @Test fun publicReadsAloneCanFollowRedirects() {
        fun request() = Request.Builder().url("https://example.org/")
        assertTrue(request().build().followRedirects)
        assertFalse(request().noRedirects().build().followRedirects)
        assertFalse(request().post(RequestBody.EMPTY).build().followRedirects)
        assertFalse(request().header("aUthorization", "test").build().followRedirects)
        assertFalse(request().header("cookie", "test").build().followRedirects)
    }

    @Test fun pkceUsesS256AndMisskeyDoesNotExportASessionCallback() {
        // RFC 7636 Appendix B.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Sources.pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertTrue(Sources.newVerifier().matches(Regex("[A-Za-z0-9_-]{43}")))
        assertFalse("callback" in Sources.misskeyAuthorizeUrl("social.example", "session"))
    }
}

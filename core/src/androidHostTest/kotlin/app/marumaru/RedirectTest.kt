package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.model.Network
import app.marumaru.model.PendingAuth
import app.marumaru.model.REDIRECT_URI
import app.marumaru.model.parseAuthRedirect
import app.marumaru.model.matchesRedirect
import app.marumaru.model.signInRedirect
import app.marumaru.platform.Url
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectTest {
    @Test fun onlyVerifiedInstallationsChooseTheWebCallback() {
        assertEquals(REDIRECT_URI, signInRedirect { false })
        if (Brand.ANDROID_AUTH_HOST.isEmpty()) {
            assertEquals(REDIRECT_URI, signInRedirect { error("Unexpected association check") })
            return
        }
        val web = "https://${Brand.ANDROID_AUTH_HOST}/auth/"
        assertEquals(web, signInRedirect { it == web })
        val custom = requireNotNull(parseAuthRedirect("$REDIRECT_URI?state=one&code=123"))
        val https = requireNotNull(parseAuthRedirect("$web?state=one&code=a%2Bb"))
        assertEquals("a+b", https.queryParameter("code"))
        for (network in listOf(Network.Loops, Network.Mastodon, Network.Pixelfed)) {
            val pending = PendingAuth(network, "server.example", "one")
            val verified = pending.copy(redirectUri = web)
            assertTrue(verified.matchesRedirect(https))
            assertFalse(pending.matchesRedirect(https))
            assertFalse(verified.matchesRedirect(custom))
            assertFalse(verified.copy(state = "other").matchesRedirect(https))
        }
        assertFalse(PendingAuth(Network.Misskey, "server.example", "one", redirectUri = web).matchesRedirect(https))
    }

    @Test fun webCallbackIsExactBeforeUrlNormalization() {
        val host = Brand.ANDROID_AUTH_HOST.ifEmpty { "example.org" }
        for (address in listOf(
            "http://$host/auth/", "https://$host:443/auth/", "https://$host.invalid/auth/",
            "https://user@$host/auth/", "https://$host/auth", "https://$host/auth//",
            "https://$host/other/../auth/", "https://$host/auth/path", "https://$host/auth/#",
        )) assertNull(parseAuthRedirect("$address?code=abc&state=one"))
    }

    @Test fun parseTheRegisteredAppCallbackBeforeCheckingState() {
        val callback = requireNotNull(parseAuthRedirect("$REDIRECT_URI?code=a%2Bb&state=example"))
        assertEquals("a+b", callback.queryParameter("code"))
        assertEquals("example", callback.queryParameter("state"))
        assertEquals("test", parseAuthRedirect("$REDIRECT_URI/?session=test")?.queryParameter("session"))
        for (other in listOf("https://auth", "$REDIRECT_URI.invalid", "$REDIRECT_URI/path", "$REDIRECT_URI@other")) {
            assertNull(parseAuthRedirect("$other?code=a&state=example"))
        }
    }

    private fun link(key: String, value: String, host: String = "auth") =
        Url(host, "") { if (it == key) value else null }

    @Test fun callbacksOnlyBelongToTheMatchingSignIn() {
        val pending = PendingAuth(Network.Mastodon, "example.invalid", "current")
        for (network in listOf(Network.Loops, Network.Mastodon)) {
            val request = pending.copy(network = network)
            assertFalse(request.matchesRedirect(link("state", "previous")))
            assertFalse(request.matchesRedirect(link("session", "current")))
            assertFalse(request.matchesRedirect(link("state", "current", "join")))
            assertTrue(request.matchesRedirect(link("state", "current")))
        }
        val misskey = pending.copy(network = Network.Misskey)
        assertFalse(misskey.matchesRedirect(link("state", "current")))
        assertFalse(misskey.matchesRedirect(link("session", "current")))
    }
}

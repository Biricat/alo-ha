package app.marumaru

import app.marumaru.model.Network
import app.marumaru.model.PendingAuth
import app.marumaru.model.REDIRECT_URI
import app.marumaru.model.parseAuthRedirect
import app.marumaru.model.matchesRedirect
import app.marumaru.platform.Url
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectTest {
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

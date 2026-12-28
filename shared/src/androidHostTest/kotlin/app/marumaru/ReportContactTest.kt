package app.marumaru

import app.marumaru.features.target
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.ui.screens.contactUri
import app.marumaru.ui.screens.manualReportUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportContactTest {
    private val post = Post("one", Network.Mastodon, "Somebody", "@one", null, Epoch, "Post body",
        host = "remote.invalid", url = "https://remote.invalid/post?query=private", via = "reader")
    private val mailbox = "feedback+support@example.invalid"
    private val form = "https://support.invalid/help"

    @Test fun onlyTheConfiguredContactLeavesTheApp() {
        val guest = post.target()
        assertEquals("mailto:$mailbox", manualReportUri(guest, mailbox, ""))
        assertEquals(form, manualReportUri(guest.copy(network = Network.Hubzilla), form, ""))
        assertEquals(form, manualReportUri(guest.copy(network = Network.Lemmy, post = null), form, ""))
        assertNull(manualReportUri(guest, "", ""))
    }

    @Test fun unrelatedPrivateAccountsAndRestrictedEmbedsNeverUseThePublicContact() {
        val privatePost = post.copy(network = Network.Private)
        val restricted = post.copy(visibility = "private")
        for (hidden in listOf(privatePost, restricted, post.copy(parent = restricted), post.copy(quoted = privatePost))) {
            assertNull(manualReportUri(hidden.target(), mailbox, "another.invalid"))
        }
        assertNull(manualReportUri(privatePost.target().copy(post = null), mailbox, ""))
        assertEquals(form, manualReportUri(privatePost.target(), form, privatePost.host))
    }

    @Test fun malformedMailboxHeadersAndUnexpectedSchemesAreNotOffered() {
        for (bad in listOf("a@b.invalid?body=abc", "a@b.invalid%0a", "a,b@example.invalid", "http://support.invalid",
            "tel:123", "https://", "https://user@host.invalid/", "https://bad.invalid/\n")) {
            assertNull(contactUri(bad))
        }
    }
}

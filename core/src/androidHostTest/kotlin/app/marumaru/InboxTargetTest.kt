package app.marumaru

import app.marumaru.features.InboxTarget
import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Post
import org.junit.Assert.*
import org.junit.Test

class InboxTargetTest {
    private val mira = Account(Network.Private, "example.invalid", "@mira", "session")
    private val kai = mira.copy(handle = "@kai")
    private fun event(a: Account) = Notice(
        "${a.key}:17", a.network, NoticeKind.Reply, null, "secret", Epoch,
        Post("17", a.network, "Lani", "@lani", null, Epoch, "Hidden", host = a.host, via = a.key),
    )

    @Test fun matchingIdsOnTheSameHostAreDistinct() {
        val reply = event(mira)
        val target = InboxTarget.id(mira, reply)
        assertTrue(target.matches(Regex("[0-9a-f]{64}\\.[0-9a-f]{64}")))
        assertNotEquals(target, InboxTarget.id(kai, event(kai)))
        val renewed = mira.copy(token = "renewed")
        assertSame(renewed, InboxTarget.account(target, listOf(kai, renewed)))
        assertSame(reply, InboxTarget.resolve(target, renewed, listOf(event(kai), reply)))
    }

    @Test fun missingOrMismatchedEventsNeverFallBackToTheOtherAccount() {
        val reply = event(mira)
        val target = InboxTarget.id(mira, reply)
        assertNull(InboxTarget.account(target, listOf(kai)))
        assertNull(InboxTarget.account(reply.id, listOf(mira)))
        assertNull(InboxTarget.resolve(target, mira, emptyList()))
        assertNull(InboxTarget.resolve(target, mira, listOf(event(kai))))
        assertNull(InboxTarget.resolve(target, kai, listOf(reply)))
        assertNull(InboxTarget.resolve(target, mira, listOf(reply.copy(post = event(kai).post))))
        assertNull(InboxTarget.resolve(target, mira, listOf(reply.copy(network = Network.Mastodon))))
    }
}

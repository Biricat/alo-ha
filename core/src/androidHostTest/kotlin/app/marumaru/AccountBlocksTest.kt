package app.marumaru

import app.marumaru.model.AccountBlocks
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.filtered
import app.marumaru.net.post
import app.marumaru.net.time
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountBlocksTest {
    private fun post(handle: String, text: String = "hello", n: Network = Network.Mastodon, host: String = "home.social", authorId: String = "", community: String? = null) =
        Post("$handle:$text", n, "a", handle, null, Instant.EPOCH, text, host = host, authorId = authorId, community = community)

    private fun shown(b: AccountBlocks, vararg posts: Post) = posts.toList().filtered(FilterSpec(fromAccounts = mapOf("acct" to b)), keepOrder = true).map { it.handle }

    @Test fun blockedPeopleHiddenWhereverTheyAppear() {
        val b = AccountBlocks(people = setOf("troll@bad.example", "did:plc:abc"))
        // A remote handle, the same person as a local account on its own server, and a Bluesky DID.
        assertEquals(listOf("@ok@good.example", "@fine.bsky.social"), shown(b,
            post("@troll@bad.example"), post("@troll", host = "bad.example"), post("@ok@good.example"),
            post("@x.bsky.social", n = Network.Bluesky, host = "bsky.app", authorId = "did:plc:abc"),
            post("@fine.bsky.social", n = Network.Bluesky, host = "bsky.app", authorId = "did:plc:zzz")))
    }

    @Test fun blockedServersAndCommunities() {
        val b = AccountBlocks(servers = setOf("bad.example"), communities = setOf("c/spam@lemmy.world"))
        assertEquals(listOf("@ok@good.example"), shown(b,
            post("@a@sub.bad.example"), post("@ok@good.example"), post("@b@lemmy.ml", n = Network.Lemmy, community = "c/Spam@lemmy.world")))
    }

    @Test fun mutedWordsWholeWordAndAll() {
        val b = AccountBlocks(words = listOf(listOf(AccountBlocks.word("cat", true)), listOf(Regex.escape("foo"), Regex.escape("bar"))))
        assertEquals(listOf("@3@x.org", "@4@x.org"), shown(b,
            post("@1@x.org", "my Cat is here"), post("@2@x.org", "#cat"), post("@3@x.org", "concatenate"),
            post("@4@x.org", "foo only"), post("@5@x.org", "bar and foo")))
    }
}

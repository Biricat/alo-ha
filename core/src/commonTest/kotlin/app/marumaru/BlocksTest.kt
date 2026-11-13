package app.marumaru

import kotlin.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Every way something gets hidden: blocks, mutes, servers, communities and words, set here or on an account. */
class BlocksTest {
    private fun post(
        handle: String, text: String = "hello", n: Network = Network.Mastodon, host: String = "home.social",
        community: String? = null, repostBy: String? = null, quoted: Post? = null, parent: Post? = null, cw: String? = null,
    ) = Post("$handle:$text:${repostBy.orEmpty()}", n, "a", handle, null, Epoch, text, cw = cw, host = host, community = community,
        repostBy = repostBy, repostByHandle = repostBy, quoted = quoted, parent = parent)

    private fun shown(f: FilterSpec, vararg posts: Post) = posts.toList().filtered(f, keepOrder = true).map { it.id }

    private fun hidden(f: FilterSpec, p: Post) = shown(f, p).isEmpty()

    @Test fun personBlockedHereByFullAddress() {
        val f = FilterSpec(hiddenPeople = setOf(personKey(Network.Mastodon, "@bob", "bad.example")))
        assertTrue(hidden(f, post("@bob", host = "bad.example")))            // local to their server
        assertTrue(hidden(f, post("@bob@bad.example")))                       // seen from another server
        assertTrue(hidden(f, post("@bob@bad.example", n = Network.Misskey)))  // on another fediverse network
        assertFalse(hidden(f, post("@bob", host = "good.example")))           // a different @bob
    }

    /** Matrix people (@name:server) in conversations: blocked here, on the account (ignore list), or by server. */
    @Test fun matrixPeople() {
        val alice = "@alice:bad.example"
        fun hides(f: FilterSpec) = f.hidesAuthor(Network.Matrix, alice, "bad.example", alice)
        assertTrue(hides(FilterSpec(hiddenPeople = setOf(personKey(Network.Matrix, alice, "bad.example")))))
        assertTrue(hides(FilterSpec(blockedDomains = setOf("bad.example"))))
        assertTrue(hides(FilterSpec(fromAccounts = mapOf("Matrix:m:me" to AccountBlocks(people = setOf(alice))))))
        assertTrue(hides(FilterSpec(fromAccounts = mapOf("Matrix:m:me" to AccountBlocks(servers = setOf("bad.example"))))))
        assertFalse(hides(FilterSpec(blockedDomains = setOf("good.example"))))
        assertEquals("alice@bad.example", authorAddress(Network.Matrix, alice, ""))
    }

    @Test fun oldBareNameBlocksStillHide() {
        assertTrue(hidden(FilterSpec(hiddenPeople = setOf("Mastodon:bob")), post("@bob", host = "bad.example")))
    }

    @Test fun serverBlockedHereCatchesItsOwnUsersAndCommunities() {
        val f = FilterSpec(blockedDomains = setOf("bad.example"))
        assertTrue(hidden(f, post("@bob", host = "bad.example")))
        assertTrue(hidden(f, post("@bob@sub.bad.example")))
        assertTrue(hidden(f, post("@a@lemmy.ml", n = Network.Lemmy, community = "c/x@bad.example")))
        assertFalse(hidden(f, post("@ok@good.example")))
    }

    @Test fun communityBlockedHereHowEverItIsWritten() {
        val f = FilterSpec(blockedCommunities = setOf(communityKey("c/Spam@lemmy.world")))
        assertTrue(hidden(f, post("@a@lemmy.ml", n = Network.Lemmy, community = "c/spam@lemmy.world")))
        assertTrue(hidden(f, post("@a@m.social", community = "spam@lemmy.world")))     // a group post seen from Mastodon
        assertFalse(hidden(f, post("@a@lemmy.ml", n = Network.Lemmy, community = "c/ham@lemmy.world")))
    }

    @Test fun repostsQuotesAndRepliesOfBlockedPeople() {
        val f = FilterSpec(hiddenPeople = setOf(personKey(Network.Mastodon, "@bob@bad.example", "")))
        val bob = post("@bob@bad.example", "bob's post")
        assertTrue(hidden(f, post("@ok@good.example", repostBy = "@bob@bad.example")))
        assertTrue(hidden(f, post("@ok@good.example", "look", quoted = bob)))
        assertTrue(hidden(f, post("@ok@good.example", "reply", parent = bob)))
    }

    @Test fun mutedWordsHereReachWarningsAndQuotes() {
        val f = FilterSpec(muted = listOf("spoiler"))
        assertTrue(hidden(f, post("@a@x.org", "fine", cw = "Spoiler!")))
        assertTrue(hidden(f, post("@a@x.org", "fine", quoted = post("@b@x.org", "a spoiler"))))
        assertFalse(hidden(f, post("@a@x.org", "fine")))
    }

    @Test fun accountBlocksPeopleServersCommunitiesWordsAndRenoteMutes() {
        val f = FilterSpec(fromAccounts = mapOf("a" to AccountBlocks(
            people = setOf("troll@bad.example"), servers = setOf("spam.example"), communities = setOf("c/x@lemmy.world"),
            words = listOf(listOf(AccountBlocks.word("crypto", true))), reposters = setOf("noisy@m.social"),
        )))
        assertTrue(hidden(f, post("@troll", host = "bad.example")))
        assertTrue(hidden(f, post("@a", host = "spam.example")))
        assertTrue(hidden(f, post("@a@lemmy.ml", n = Network.Lemmy, community = "!x@lemmy.world")))
        assertTrue(hidden(f, post("@a@x.org", "buy Crypto now")))
        assertTrue(hidden(f, post("@a@x.org", repostBy = "@noisy@m.social")))
        assertFalse(hidden(f, post("@noisy@m.social")))                       // their own posts still show
    }

    @Test fun notificationsFromHiddenPeopleOrMutedWords() {
        val f = FilterSpec(hiddenPeople = setOf(personKey(Network.Mastodon, "@bob@bad.example", "")), muted = listOf("spoiler"))
        val bob = Person(Network.Mastodon, "1", "Bob", "@bob", null, "bad.example")
        assertTrue(f.hidesNotice(Notice("1", Network.Mastodon, NoticeKind.Follow, bob, "", Epoch)))
        assertTrue(f.hidesNotice(Notice("2", Network.Mastodon, NoticeKind.Mention, null, "", Epoch, post("@x@y.org", "big spoiler"))))
        assertFalse(f.hidesNotice(Notice("3", Network.Mastodon, NoticeKind.Follow, bob.copy(handle = "@ann"), "", Epoch)))
    }

    @Test fun blockedCommunitiesAreNotSuggested() {
        val f = FilterSpec(blockedCommunities = setOf("spam@lemmy.world"), fromAccounts = mapOf("a" to AccountBlocks(communities = setOf("c/junk@lemmy.ml"))))
        fun c(name: String) = Showcase(Network.Lemmy, "community", "1", "lemmy.world", name, "", null, name)
        assertTrue(f.hidesShowcase(c("spam@lemmy.world")))
        assertTrue(f.hidesShowcase(c("junk@lemmy.ml")))
        assertFalse(f.hidesShowcase(c("ham@lemmy.world")))
    }

    @Test fun blockedServersAreNeverAsked() {
        val f = FilterSpec(blockedDomains = setOf("bad.example"), fromAccounts = mapOf("a" to AccountBlocks(servers = setOf("spam.example"))))
        assertEquals(setOf("bad.example", "spam.example"), f.blockedServers())
    }
}

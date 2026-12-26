package app.marumaru

import app.marumaru.features.Feeds
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.Page
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking

/** Two accounts on one private network share its feed. */
class OneFeedTest {
    private val sam = Account(Network.Private, "friends.example", "@sam", "s")
    private val kim = Account(Network.Private, "friends.example", "@kim", "k")
    private val work = Account(Network.Private, "work.example", "@sam", "w")
    private val masto = Account(Network.Mastodon, "a.example", "@sam", "m")
    private val all = listOf(sam, kim, work, masto)
    private fun feed(a: Account, kind: String = "network") = FeedSource(a.key, a.network, kind, "", "Feed", "")
    private fun post(id: String, at: Long, a: Account) = Post(id, Network.Private, "a", "@a", null, Instant.fromEpochSeconds(at), id, host = a.host, via = a.key)

    @Test fun eachNetworkOnce() {
        val pinned = listOf(feed(masto, "local"), feed(kim), feed(sam), feed(work), feed(masto, "home"))
        assertEquals(listOf(feed(masto, "local"), feed(kim), feed(work), feed(masto, "home")), Feeds.onePerNetwork(pinned, all))
        assertEquals(listOf(kim, sam), Feeds.viewers(feed(kim), all))
        assertEquals(listOf(masto), Feeds.viewers(feed(masto, "local"), all))
        assertEquals(emptyList(), Feeds.viewers(feed(kim), listOf(sam)))
    }

    @Test fun everyPostOnceFromTheFirstWhoSeesIt() = runBlocking {
        val pages = mapOf(
            (kim.key to null) to Page(listOf(post("both", 30, kim), post("kims", 10, kim)), "k2"),
            (sam.key to null) to Page(listOf(post("both", 30, sam), post("sams", 20, sam)), null),
            (kim.key to "k2") to Page(listOf(post("old", 5, kim)), null),
        )
        val asked = mutableListOf<Pair<String, String?>>()
        suspend fun page(c: String?) = Feeds.fetchAll(feed(kim), listOf(kim, sam), {}, c) { s, a, at -> assertEquals(a.key, s.account); asked += a.key to at; pages.getValue(a.key to at) }
        val first = page(null)
        assertEquals(listOf("both" to kim.key, "sams" to sam.key, "kims" to kim.key), first.posts.map { it.id to it.via })
        asked.clear()
        val second = page(assertNotNull(first.next))
        assertEquals(listOf("old"), second.posts.map { it.id })
        assertNull(second.next)
        assertEquals(listOf<Pair<String, String?>>(kim.key to "k2"), asked) // sam's had already ended
    }

    @Test fun oneAccountFailingLeavesTheOther() = runBlocking {
        val p = Feeds.fetchAll(feed(kim), listOf(kim, sam), {}, null) { _, a, _ -> if (a == kim) error("signed out") else Page(listOf(post("sams", 20, sam)), null) }
        assertEquals(listOf("sams"), p.posts.map { it.id })
        assertNotNull(p.next) // kim's is asked again
        assertFailsWith<IllegalStateException> { Feeds.fetchAll(feed(kim), listOf(kim, sam), {}, null) { _, _, _ -> error("offline") } }
        Unit
    }
}

package app.marumaru

import app.marumaru.features.CustomFeed
import app.marumaru.features.CustomFeeds
import app.marumaru.features.CustomSource
import app.marumaru.features.FeedStep
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.publicNetworks
import app.marumaru.net.HttpError
import app.marumaru.net.Page
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomServerJobsTest {
    private val tag = CustomSource(CustomSource.Kind.Tag, "orchids", servers = listOf(
        "garden.example", "https://GARDEN.example.:443/", "garden.example:8443", "garden.example:08443",
    ))

    @Test fun explicitSearchesHaveIndependentOpaqueKeysAndOneJobPerAuthority() {
        val sources = listOf(tag, tag.copy(kind = CustomSource.Kind.Keyword))
        val feed = CustomFeed("one", "Garden", sources.map { FeedStep(FeedStep.Type.Bring, it) })
        val jobs = CustomFeeds.jobs(feed, emptyList()) {}
        val hosts = listOf("garden.example", "garden.example:8443")
        assertEquals(hosts + hosts, jobs.map { it.host })
        assertEquals(listOf("Tag", "Tag", "Keyword", "Keyword"), jobs.map { it.operation })
        assertEquals(4, jobs.map { it.label }.distinct().size)
        assertEquals(4, jobs.map { it.key }.distinct().size)
        val keys = jobs.map { it.key }.toSet()
        assertTrue(keys.none { tag.value in it || "garden.example" in it })
        for (edited in listOf(feed.copy(id = "other"), feed.leaveOut(FeedStep.Field.Words, "orchids"))) {
            assertTrue(CustomFeeds.jobs(edited, emptyList()) {}.none { it.key in keys })
        }
    }

    @Test fun aliasesNeverHideAnExplicitSignInOrBorrowItWhenListedAlone() = runBlocking {
        if (Network.Friendica !in publicNetworks) return@runBlocking
        val author = Account(Network.Friendica, "garden.example", "@a", "fixture")
        val alias = "garden.example:443"
        val accounts = listOf(author.copy(network = Network.Private, host = alias),
            author.copy(network = Network.Mastodon, host = alias),
            author.copy(host = "garden.example:8443"), author)
        val reads = mutableListOf<String>()
        fun job(servers: List<String>) = CustomFeeds.serverJobs(tag.copy(servers = servers), accounts, {
            Network.Friendica
        }) { _, host, readers, _ ->
            reads += host
            assertEquals(listOf(author), readers)
            Page(emptyList(), null)
        }.single()
        for (servers in listOf(listOf(alias, author.host), listOf(author.host, alias))) {
            val search = job(servers)
            assertEquals(author.host, search.host)
            search.load(null)
        }
        val error = runCatching { job(listOf(alias)).load(null) }.exceptionOrNull()
        assertTrue(error is CustomFeeds.UnavailableSource)
        assertEquals(listOf(author.host, author.host), reads)
    }

    @Test fun slowServerCannotHoldAnotherServersPagesOrBorrowItsReader() = runBlocking {
        if (Network.Mastodon !in publicNetworks) return@runBlocking
        val author = Account(Network.Mastodon, "garden.example", "@a", "fixture")
        val accounts = listOf(author.copy(host = "elsewhere.example"), author,
            author.copy(network = Network.Private), author.copy(host = "garden.example:9443"))
        val detections = ConcurrentHashMap<String, Int>()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val caller = Thread.currentThread()
        val (fast, slow) = CustomFeeds.serverJobs(tag, accounts, { host ->
            assertTrue(Thread.currentThread() !== caller)
            detections.merge(host, 1, Int::plus)
            Network.Mastodon
        }) { network, host, readers, cursor ->
            assertEquals(Network.Mastodon, network)
            if (host == author.host) {
                assertEquals(listOf(author), readers)
                Page(emptyList(), if (cursor == null) "fast-next" else "after-$cursor")
            } else {
                assertTrue(readers.isEmpty())
                entered.complete(Unit)
                release.await()
                throw HttpError(429, "", "Busy", "300")
            }
        }
        assertTrue(detections.isEmpty())
        val blocked = async { runCatching { slow.load(null) }.exceptionOrNull() }
        try {
            withTimeout(5_000) {
                entered.await()
                val first = fast.load(null)
                assertEquals("fast-next", first.next)
                assertEquals("after-fast-next", fast.load(first.next).next)
                assertEquals(first, fast.load(null))
                assertFalse(blocked.isCompleted)
            }
        } finally {
            release.complete(Unit)
        }
        assertEquals("300", (blocked.await() as? HttpError)?.retryAfter)
        assertEquals(mapOf("garden.example" to 1, "garden.example:8443" to 1), detections)
    }

    @Test fun mismatchedOrUnsupportedSoftwareCannotStartASearch() = runBlocking {
        val restricted = tag.copy(networks = setOf(Network.Mastodon), servers = listOf("garden.example"))
        var reads = 0
        for ((source, network) in listOf(restricted to Network.Misskey, restricted.copy(networks = emptySet()) to Network.Lemmy)) {
            val job = CustomFeeds.serverJobs(source, emptyList(), { network }) { _, _, _, _ ->
                reads++
                Page(emptyList(), null)
            }.single()
            assertTrue(runCatching { job.load(null) }.exceptionOrNull() is CustomFeeds.UnavailableSource)
        }
        assertEquals(0, reads)
    }

    @Test fun nodeInfoMustDescribeTheSameHttpsAuthority() {
        val host = "garden.example"
        assertTrue(CustomFeeds.sameServerLink(host, "https://GARDEN.example.:443/nodeinfo/2.0"))
        assertTrue(CustomFeeds.sameServerLink("$host:8443", "https://$host:8443/nodeinfo/2.1"))
        assertFalse(CustomFeeds.sameServerLink(host, "http://$host/nodeinfo"))
        assertFalse(CustomFeeds.sameServerLink(host, "https://$host:8443/nodeinfo"))
        assertFalse(CustomFeeds.sameServerLink(host, "https://$host@other.example/nodeinfo"))
        assertFalse(CustomFeeds.sameServerLink(host, "https://other.example/nodeinfo"))
    }
}

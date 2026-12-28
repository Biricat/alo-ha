package app.marumaru

import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.FilterSpec
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.networks.private.PrivateNet
import app.marumaru.ui.screens.allowPrefetch
import app.marumaru.ui.screens.allowsAutomaticPreviews
import app.marumaru.ui.screens.previewWindow
import app.marumaru.ui.screens.requests
import app.marumaru.ui.screens.shouldSaveData
import app.marumaru.ui.state.Preview
import app.marumaru.ui.state.PreviewQueue
import app.marumaru.ui.state.previewServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPreviewsTest {
    private fun thumb(i: Int) = "https://photos.example/$i.jpg"
    private fun photo(i: Int) = Post("$i", Network.Mastodon, "Lee", "@lee", null, Epoch, "Test",
        media = listOf(Media("https://photos.example/$i-original.jpg", thumb(i), 1f)))
    private val filter = FilterSpec(muted = listOf("spoiler"))

    @Test fun lowDataModeIsIndependentOfTheMeteredPreference() {
        for (metered in listOf(false, true)) {
            assertTrue(shouldSaveData(dataSaver = false, metered = metered, constrained = true))
            assertFalse(shouldSaveData(dataSaver = false, metered = metered, constrained = false))
            assertEquals(metered, shouldSaveData(dataSaver = true, metered = metered, constrained = false))
        }
    }

    @Test fun losingConnectivityOrEnteringLowDataModeStopsQueuedPreviews() = runBlocking {
        val one = Preview(thumb(1), 360, 360)
        val two = Preview(thumb(2), 360, 360)
        val calls = mutableListOf<Preview>()
        var online = true
        var constrained = false
        val queue = PreviewQueue(this, { allowPrefetch(online, shouldSaveData(false, true, constrained)) }) {
            calls += it
            constrained = true
        }
        suspend fun drain() = coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        try {
            queue.update(this, listOf(one, two))
            online = false
            drain()
            assertTrue(calls.isEmpty())
            online = true
            queue.update(this, listOf(one, two))
            drain()
            assertEquals(listOf(one), calls)
            constrained = false
            queue.update(this, listOf(two))
            drain()
            assertEquals(listOf(one, two), calls)
        } finally {
            queue.cancel()
        }
    }

    @Test fun screenAheadFollowsDirectionEvenWhenAPageArrivesAtRest() {
        val posts = List(30, ::photo)
        val ahead = checkNotNull(previewWindow(4, 6, true, false, 1080))
        assertTrue(ahead.requests(posts.take(6), filter, false, false).isEmpty())
        assertEquals((6..8).map(::thumb), ahead.requests(posts, filter, false, false).map { it.url })
        val back = checkNotNull(previewWindow(4, 6, true, true, 1080))
        assertEquals((2 downTo 0).map(::thumb), back.requests(posts, filter, false, false).map { it.url })
        assertNull(previewWindow(null, null, false, false, 0))
        val grid = checkNotNull(previewWindow(0, 14, false, false, 360))
        assertEquals(6, grid.requests(posts, filter, false, false).size)
        assertEquals(2, grid.requests(posts, filter, true, false).size)
        assertEquals(240, grid.requests(posts, filter, false, true).first().width)
    }

    @Test fun invalidServerDimensionsUseASquareThumbnail() {
        val window = checkNotNull(previewWindow(0, 0, false, false, 360))
        val post = photo(1)
        for (aspect in listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -2f)) {
            val malformed = post.copy(media = listOf(post.media.single().copy(aspect = aspect)))
            val preview = window.requests(listOf(photo(0), malformed), filter, false, false).single()
            assertEquals(360, preview.height)
        }
    }

    @Test fun linksInPrivatePostsNeverStartAutomaticRequests() {
        for (target in listOf("https://outside.example/page", "https://youtu.be/abc123", "https://server.test/@a/123")) {
            val post = photo(1).copy(text = target)
            assertTrue(post.allowsAutomaticPreviews)
            assertFalse(post.copy(network = Network.Private).allowsAutomaticPreviews)
        }
    }

    @Test fun noOriginalMovieHiddenOrPrivateContent() {
        val p = photo(1)
        val media = p.media.single()
        val posts = listOf(p.copy(text = "spoiler"), p.copy(covered = true), p.copy(nsfw = true),
            p.copy(cw = "warning"), p.copy(picturesPending = true), p.copy(network = Network.Private),
            p.copy(media = listOf(media.copy(thumb = null))),
            p.copy(media = listOf(media.copy(url = "loop.gif"))),
            p.copy(media = listOf(media.copy(video = true, thumb = "https://photos.example/movie.mp4"))),
            p.copy(media = listOf(media.copy(sensitive = true))), p, p)
        val window = checkNotNull(previewWindow(12, 23, false, true, 800))
        assertEquals(listOf(thumb(1)), window.requests(posts, filter, false, false).map { it.url })
    }

    @Test fun privateHostNeverGetsASpeculativeRequestEvenAfterAccountSwitch() = runBlocking {
        val user = Account(Network.Private, "photos.example", "@alice", "test")
        val calls = mutableListOf<Preview>()
        val queue = PreviewQueue(this, { true }) { calls += it }
        val candidate = Preview(thumb(1), 360, 360)
        try {
            queue.update(this, listOf(candidate))
            PrivateNet.useAccounts(listOf(user))
            val window = checkNotNull(previewWindow(0, 0, false, false, 360))
            assertTrue(window.requests(listOf(photo(0), photo(1)), filter, false, false).isEmpty())
            coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
            PrivateNet.useAccounts(listOf(user.copy(handle = "@bob")))
            assertTrue(window.requests(listOf(photo(0), photo(1)), filter, false, false).isEmpty())
            assertTrue(calls.isEmpty())
        } finally {
            queue.cancel()
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun cancelledRequestsCanRetryAndThePreviousFeedCannotCancelItsReplacement() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val retried = CompletableDeferred<Unit>()
        val first = Any()
        val second = Any()
        val one = Preview(thumb(1), 360, 360)
        val two = Preview(thumb(2), 360, 360)
        val calls = mutableListOf<Preview>()
        var allowed = true
        val queue = PreviewQueue(this, { allowed }) {
            calls += it
            if (started.complete(Unit)) awaitCancellation()
            allowed = false
            retried.complete(Unit)
        }
        try {
            queue.update(first, listOf(one, two))
            withTimeout(3000) { started.await() }
            queue.update(second, listOf(one, two))
            queue.cancel(first)
            withTimeout(3000) { retried.await() }
            assertEquals(listOf(one, one), calls)
        } finally {
            queue.cancel()
        }
    }

    @Test fun groupByImageOriginIgnoringPathQueryCaseAndDefaultPort() {
        assertEquals("cdn.example", previewServer("https://CDN.example.:443/one?other=host:8443"))
        assertEquals("cdn.example:8443", previewServer("https://cdn.example:8443/two"))
        assertNull(previewServer("http://cdn.example/a"))
        assertNull(previewServer("https://user@cdn.example/a"))
        try {
            PrivateNet.useAccounts(listOf(Account(Network.Private, "cdn.example:8443", "@reader", "test")))
            assertNull(previewServer("https://cdn.example:8443/private"))
        } finally {
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun aPrivateImageSessionOnlyBlocksItsOwnHttpsAuthority() = runBlocking {
        val user = Account(Network.Private, "cdn.example", "@reader", "test")
        val allowed = Preview("https://cdn.example:8443/public", 360, 360)
        val blocked = Preview("https://cdn.example:443/private", 360, 360)
        val calls = mutableListOf<Preview>()
        val queue = PreviewQueue(this, { true }) { calls += it }
        try {
            PrivateNet.useAccounts(listOf(user))
            val session = checkNotNull(PrivateNet.imageSession(user.host))
            assertNull(PrivateNet.imageToken("cdn.example:8443", true, session))
            queue.update(this, listOf(blocked, allowed))
            coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
            assertEquals(listOf(allowed), calls)
            for (alias in listOf("cdn.example:443", "CDN.example.:0443")) {
                PrivateNet.useAccounts(listOf(user.copy(host = alias)))
                assertNull(previewServer("https://cdn.example/private"))
                assertNull(previewServer("https://CDN.example.:443/private"))
                assertEquals("cdn.example:8443", previewServer(allowed.url))
            }
            PrivateNet.useAccounts(listOf(user.copy(host = "cdn.example:08443")))
            assertNull(previewServer(allowed.url))
            assertEquals("cdn.example", previewServer("https://cdn.example/public"))
        } finally {
            queue.cancel()
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun ambiguousOrMalformedImageOriginsAreNeverSpeculative() {
        for (authority in listOf("user@cdn.example:8443", "cdn.example:", "cdn.example:0", "cdn.example:08443",
            "cdn.example:+8443", "cdn.example:65536", "cdn.example:8443:443", "cdn.example\\other", "cdn.example :8443")) {
            assertNull(authority, previewServer("https://$authority/photo"))
        }
        assertNull(previewServer("http://cdn.example:8443/photo"))
    }

    @Test fun twoServersOverlapButEachServerIsSerialAndDuplicateUrlsAreSkipped() = runBlocking {
        val a1 = Preview(thumb(1), 360, 360)
        val a2 = Preview("https://PHOTOS.example:443/2.jpg", 360, 360)
        val b = Preview("https://second.example/image", 360, 360)
        val c = Preview("https://third.example/image", 360, 360)
        val holdA = CompletableDeferred<Unit>()
        val holdB = CompletableDeferred<Unit>()
        val busy = CompletableDeferred<Unit>()
        val third = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val calls = mutableListOf<Preview>()
        val queue = PreviewQueue(this, { true }) { item ->
            calls += item
            if (calls.size == 2) busy.complete(Unit)
            when (item) {
                a1 -> holdA.await()
                b -> holdB.await()
                c -> third.complete(Unit)
                a2 -> finished.complete(Unit)
                else -> error("Unexpected preview")
            }
        }
        try {
            queue.update(this, listOf(a1, a2, b, b, c))
            withTimeout(3000) { busy.await() }
            assertEquals(listOf(a1, b), calls)
            holdB.complete(Unit)
            withTimeout(3000) { third.await() }
            assertEquals(listOf(a1, b, c), calls)
            holdA.complete(Unit)
            withTimeout(3000) { finished.await() }
            assertEquals(listOf(a1, b, c, a2), calls)
        } finally {
            queue.cancel()
        }
    }

    @Test fun replacingAWindowCancelsBothHostsAndTheirWaitingRequests() = runBlocking {
        val a = Preview(thumb(1), 360, 360)
        val b = Preview("https://second.example/image", 360, 360)
        val c = Preview("https://third.example/image", 360, 360)
        val replacement = Preview(thumb(2), 360, 360)
        val busy = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        val calls = mutableListOf<Preview>()
        var cancelled = 0
        val queue = PreviewQueue(this, { true }) {
            calls += it
            if (it == replacement) done.complete(Unit)
            else {
                if (calls.size == 2) busy.complete(Unit)
                try { awaitCancellation() } finally { cancelled++ }
            }
        }
        try {
            queue.update(Any(), listOf(a, b, c))
            withTimeout(3000) { busy.await() }
            queue.update(Any(), listOf(replacement))
            withTimeout(3000) { done.await() }
            assertEquals(2, cancelled)
            assertEquals(listOf(a, b, replacement), calls)
        } finally {
            queue.cancel()
        }
    }

    @Test fun signedInWhileWaitingDoesNotDispatchAndAnErrorDoesNotStopTheNextPreview() = runBlocking {
        val a = Preview(thumb(1), 360, 360)
        val b = Preview("https://second.example/image", 360, 360)
        val c = Preview("https://third.example/image", 360, 360)
        val d = Preview("https://second.example/recovery", 360, 360)
        val release = CompletableDeferred<Unit>()
        val busy = CompletableDeferred<Unit>()
        val calls = mutableListOf<Preview>()
        val queue = PreviewQueue(this, { true }) {
            calls += it
            if (calls.size == 2) busy.complete(Unit)
            release.await()
            if (it == b) error("Offline")
        }
        try {
            queue.update(this, listOf(a, b, c, d))
            withTimeout(3000) { busy.await() }
            PrivateNet.useAccounts(listOf(Account(Network.Private, "third.example", "@reader", "test")))
            release.complete(Unit)
            coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
            assertEquals(listOf(a, b, d), calls)
        } finally {
            queue.cancel()
            PrivateNet.useAccounts(emptyList())
        }
    }
}

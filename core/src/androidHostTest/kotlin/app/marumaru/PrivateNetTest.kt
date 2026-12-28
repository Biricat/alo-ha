package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.features.Social
import app.marumaru.features.Feeds
import app.marumaru.model.Media
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.net.get
import app.marumaru.net.http
import app.marumaru.net.loopbackClient
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.networks.private.NetManifest
import app.marumaru.networks.private.PrivateNet
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Runs Alo-ha's private-network client against a tiny local server that follows docs/private-networks.md. */
class PrivateNetTest {
    private lateinit var server: HttpServer
    private val seen = mutableListOf<String>()
    private val host = "127.0.0.1"
    private lateinit var m: NetManifest

    private val alice = """{"id":"u1","username":"alice","name":"Alice","avatar":"/a.jpg"}"""
    private fun post(id: String, replyTo: String? = null, text: String = "hi") =
        """{"id":"$id","author":$alice,"text":"$text","replyTo":${replyTo?.let { "\"$it\"" } ?: "null"},"created":"2026-11-09T10:00:00Z","likes":2,"replies":0,"liked":true,
           "media":[{"url":"/m/1.jpg","type":"image","alt":"dog","width":300,"height":200}]}"""

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/alo-ha/v1") { ex ->
            val path = ex.requestURI.toString().removePrefix("/alo-ha/v1")
            seen += "${ex.requestMethod} $path auth=${ex.requestHeaders.getFirst("Authorization")}"
            val (code, body) = when {
                path == "/login" -> 200 to """{"token":"t0k","user":$alice}"""
                path == "/password/code" -> 204 to ""
                path == "/password/reset" -> if ("\"code\":\"123456\"" in ex.requestBody.readBytes().decodeToString()) 204 to "" else 400 to """{"error":"That code is wrong or has expired."}"""
                ex.requestHeaders.getFirst("Authorization") != "Bearer t0k" -> 401 to """{"error":"sign in first"}"""
                path.startsWith("/feed") && "cursor=c2" in path -> 200 to """{"items":[${post("p2")}],"next":null}"""
                path.startsWith("/feed") -> 200 to """{"items":[${post("p1")}],"next":"c2"}"""
                path == "/posts/p1/thread" -> 200 to """{"ancestors":[],"post":${post("p1")},"replies":[${post("r2", "r1")},${post("r1", "p1")}]}"""
                path == "/posts/p1/like" -> 204 to ""
                else -> 404 to """{"error":"no"}"""
            }
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, if (code == 204) -1 else bytes.size.toLong())
            if (code != 204) ex.responseBody.use { it.write(bytes) } else ex.close()
        }
        server.start()
        loopbackClient.set(http.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            check(request.url.isHttps && request.url.host == host && request.url.port == 443)
            val local = request.url.newBuilder().scheme("http").port(server.address.port).build()
            chain.proceed(request.newBuilder().url(local).build())
        }.build())
        m = PrivateNet.parse("""{"alo-ha":1,"name":"Friends","api":"/alo-ha/v1","features":["notifications"]}""")
        PrivateNet.remember(host, m)
    }

    @After fun stop() {
        loopbackClient.remove()
        server.stop(0)
    }

    private fun account() = PrivateNet.authenticate(host, m, "@alice", "pw", signUp = false, invite = null)

    @Test fun signsInAndKeepsTheDescription() {
        val a = account()
        assertEquals(Network.Private, a.network)
        assertEquals("@alice", a.handle)
        assertEquals("t0k", a.token)
        assertEquals("Friends", PrivateNet.parse(a.extra!!).name)
        assertTrue(seen.first().startsWith("POST /login auth=null"))
    }

    @Test fun resetsAForgottenPassword() {
        PrivateNet.sendCode(host, m, "@alice")
        val e = runCatching { PrivateNet.resetPassword(host, m, "alice", "000000", "new-pass") }.exceptionOrNull()
        assertEquals("That code is wrong or has expired.", e?.message)
        PrivateNet.resetPassword(host, m, "alice", " 123456 ", "new-pass")
        assertEquals(listOf("POST /password/code auth=null", "POST /password/reset auth=null", "POST /password/reset auth=null"), seen.toList())
        assertEquals("Username", m.signInWith)
        assertEquals("Username or email", m.copy(features = listOf("reset-password")).signInWith)
    }

    @Test fun pagesTheFeedAndMapsPosts() {
        val a = account()
        val first = PrivateNet.feed(a, null)
        assertEquals("c2", first.next)
        val p = first.posts.single()
        assertEquals("pn:$host:p1", p.id)
        assertEquals("Alice", p.author)
        assertEquals("https://$host/a.jpg", p.avatar)
        assertEquals("https://$host/m/1.jpg", p.media.single().url)
        assertEquals(1.5f, p.media.single().aspect!!, 0.001f)
        assertTrue(p.liked)
        assertNull(p.url) // no share link
        val second = PrivateNet.feed(a, "c2")
        assertNull(second.next)
        assertEquals("p2", second.posts.single().nativeId)
    }

    @Test fun threadsNestRepliesByWhatTheyAnswer() {
        val a = account()
        val t = PrivateNet.thread(a, PrivateNet.feed(a, null).posts.single())
        assertEquals(listOf("r1" to 1, "r2" to 2), t.replies.map { it.first.nativeId to it.second })
    }

    @Test fun privateVideoUsesAnHttpsLinkWithoutAppendingCredentials() {
        val video = Media("/clip.mp4?expires=123&signature=fixture", null, null, video = true)
        val p = Post("p", Network.Private, "A", "@a", null, Epoch, "", host = host, via = "reader")
        assertEquals("https://$host${video.url}", Feeds.playableUrl(p, video, 720))
        val cdn = "https://cdn.example/clip.mp4?signature=fixture"
        assertEquals(cdn, Feeds.playableUrl(p, video.copy(url = cdn), 720))
        for (bad in listOf("http://$host/v", "//other.test/v", "content://media/1", "file:///clip", "https://name@other.test/v")) {
            assertTrue(bad, runCatching { Feeds.playableUrl(p, video.copy(url = bad), 720) }.isFailure)
        }
    }

    @Test fun likesSendTheToken() {
        val a = account()
        PrivateNet.setLiked(a, PrivateNet.feed(a, null).posts.single(), true)
        assertTrue(seen.any { it == "POST /posts/p1/like auth=Bearer t0k" })
    }

    @Test fun picturesGetTheTokenOnlyOnTheirOwnServerOverHttps() {
        PrivateNet.useAccounts(listOf(account(), Account(Network.Mastodon, "mastodon.social", "@me", "secret")))
        assertEquals("t0k", PrivateNet.imageToken(host, https = true))
        assertNull(PrivateNet.imageToken(host, https = false))
        assertNull(PrivateNet.imageToken("elsewhere.test", https = true))
        assertNull(PrivateNet.imageToken("mastodon.social", https = true))
        PrivateNet.useAccounts(emptyList())
        assertNull(PrivateNet.imageToken(host, https = true))
    }

    @Test fun ktorImagesUseTheDefaultHttpsSessionOnlyForOmittedOrDefaultPorts() {
        val primary = Account(Network.Private, host, "@alice", "primary")
        val other = primary.copy(host = "$host:8443", token = "other")
        try {
            PrivateNet.useAccounts(listOf(primary, other))
            val session = requireNotNull(PrivateNet.imageSession(host))
            val custom = requireNotNull(PrivateNet.imageSession(other.host))
            assertEquals(primary.token, PrivateNet.imageToken(host, 0, true, session))
            assertEquals(primary.token, PrivateNet.imageToken(host, 443, true, session))
            assertEquals(other.token, PrivateNet.imageToken(host, 8443, true, custom))
            assertNull(PrivateNet.imageToken(host, 8443, true, session))
            assertNull(PrivateNet.imageToken(host, 0, true, custom))
            assertNull(PrivateNet.imageToken(host, 0, false, session))
            assertNull(PrivateNet.imageToken(host, 0, true, null))
            PrivateNet.useAccounts(listOf(primary.copy(token = "renewed")))
            assertNull(PrivateNet.imageToken(host, 0, true, session))
        } finally {
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun aQueuedPictureCannotUseAnotherAccountsSession() {
        val first = account()
        PrivateNet.useAccounts(listOf(first))
        val session = requireNotNull(PrivateNet.imageSession(host))
        assertFalse(session.contains(first.token))
        PrivateNet.useAccounts(listOf(first))
        assertEquals(session, PrivateNet.imageSession(host))
        assertEquals(first.token, PrivateNet.imageToken(host, true, session))
        PrivateNet.useAccounts(listOf(first, first.copy(handle = "@other", token = "other")))
        assertNull(PrivateNet.imageToken(host, true, session))
        assertNull(PrivateNet.imageToken(host, true, null))
        PrivateNet.useAccounts(emptyList())
        assertNull(PrivateNet.imageSession(host))
        PrivateNet.useAccounts(listOf(first))
        assertNull(PrivateNet.imageToken(host, true, session))
        PrivateNet.useAccounts(emptyList())
    }

    @Test fun simultaneousImageReadersAreBoundToTheirOwnOriginAndCredential() {
        val a = account()
        val b = a.copy(handle = "@other", token = "other")
        try {
            PrivateNet.useAccounts(listOf(a, b))
            val first = requireNotNull(PrivateNet.imageSession(host, a.key))
            val second = requireNotNull(PrivateNet.imageSession(host, b.key))
            assertFalse(first == second)
            assertNull(PrivateNet.imageToken(host, true))
            assertNull(PrivateNet.imageSession(host, "missing"))
            assertEquals(a.token, PrivateNet.imageToken("$host:443", true, first))
            assertEquals(b.token, PrivateNet.imageToken(host, true, second))
            assertNull(PrivateNet.imageToken("$host:8443", true, first))
            assertNull(PrivateNet.imageToken(host, false, second))
            PrivateNet.useAccounts(listOf(b, a.copy(token = "renewed")))
            assertNull(PrivateNet.imageToken(host, true, first))
            assertEquals(second, PrivateNet.imageSession(host, b.key))
            val renewed = requireNotNull(PrivateNet.imageSession(host, a.key))
            assertEquals("renewed", PrivateNet.imageToken(host, true, renewed))
            PrivateNet.useAccounts(listOf(b))
            assertFalse(PrivateNet.hasImageSession(host, renewed))
            assertFalse(renewed in PrivateNet.activeImageSessions())
            assertTrue(second in PrivateNet.activeImageSessions())
            assertEquals(second, PrivateNet.imageSession(host, b.key))
        } finally {
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun refusedRequestsShowTheServersMessage() {
        val a = account().copy(token = "wrong")
        val e = runCatching { PrivateNet.feed(a, null) }.exceptionOrNull()
        assertEquals("sign in first", e?.message)
    }

    @Test fun findsTheApiUnderTheNewAndOldName() {
        val new = PrivateNet.parse("""{"alo-ha":1,"name":"F"}""", api = "/alo-ha/v1") // from alo-ha.json
        assertEquals("https://$host/alo-ha/v1", PrivateNet.base(new, host))
        // Saved with an account, the address is kept, so it isn't taken for an old one.
        val saved = kotlinx.serialization.json.Json.encodeToString(NetManifest.serializer(), new)
        assertEquals("https://$host/alo-ha/v1", PrivateNet.base(PrivateNet.parse(saved), host))
        // Accounts saved before the rename don't say which version or address they use.
        assertEquals("https://$host/marumaru/v1", PrivateNet.base(PrivateNet.parse("""{"name":"F"}"""), host))
        assertEquals("https://$host/v2", PrivateNet.base(m.copy(api = "https://$host:443/v2/"), host))
        assertEquals("https://friends.example:8443/v2", PrivateNet.base(m.copy(api = "https://FRIENDS.example:8443/v2"), "friends.example:8443"))
    }

    @Test fun privateApiMustRemainOnTheNetworksHttpsOrigin() {
        for (address in listOf(
            "https://other.test/api", "https://$host.other.test/api", "http://$host/api", "https://$host:8443/api",
            "https://$host@other.test/api", "https://$host\\other.test/api", "//other.test/api", "/api?query", "/api#fragment"
        )) {
            val invalid = m.copy(api = address)
            assertTrue(address, runCatching { PrivateNet.base(invalid, host) }.isFailure)
        }
        val invalid = m.copy(api = "//other.test/api")
        PrivateNet.remember(host, invalid)
        assertTrue(runCatching { PrivateNet.authenticate(host, invalid, "alice", "pw", false, null) }.isFailure)
        assertTrue(runCatching { PrivateNet.resetPassword(host, invalid, "alice", "1234", "pw") }.isFailure)
        assertTrue(runCatching { PrivateNet.feed(Account(Network.Private, host, "@alice", "t0k"), null) }.isFailure)
        assertTrue(seen.isEmpty())
    }

    @Test fun discoveryRejectsChangedOriginsAndDoesNotReplaceTheSavedDescription() {
        server.createContext("/.well-known/alo-ha.json") { ex ->
            val body = """{"alo-ha":1,"name":"Other","api":"https://elsewhere.test/v1"}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        assertTrue(runCatching { PrivateNet.discover(host) }.isFailure)
        assertEquals(m, PrivateNet.manifest(host))
        assertTrue(seen.isEmpty())
    }

    @Test fun discoveryAndSignInNeverFollowRedirects() {
        for (endpoint in listOf("/.well-known/alo-ha.json", "/alo-ha/v1/login")) {
            server.createContext(endpoint) { ex ->
                ex.responseHeaders.set("Location", "http://127.0.0.1:${server.address.port}/alo-ha/v1/feed")
                ex.sendResponseHeaders(307, -1)
                ex.close()
            }
        }
        assertTrue(runCatching { PrivateNet.discover(host) }.isFailure)
        assertTrue(runCatching { account() }.isFailure)
        assertTrue(seen.isEmpty())
    }

    @Test fun visitingRepliesHandlesCyclesDuplicateIdsAndLongChains() {
        fun reply(id: String, parent: String) = Post(id, Network.Private, "A", "@a", null, Epoch, "", nativeId = id, threadId = parent)
        val malformed = listOf(
            reply("root", "root"), reply("a", "root"), reply("b", "a"), reply("a", "b"),
            reply("a", "a"), reply("c", "c"), reply("d", "missing"), reply("d", "missing"),
        )
        assertEquals(listOf("a" to 1, "b" to 2, "c" to 1, "d" to 1),
            PrivateNet.orderedReplies("root", malformed).map { it.first.nativeId to it.second })
        val deep = (1..10_000).map { reply(it.toString(), (it - 1).toString()) }
        assertEquals(10_000, PrivateNet.orderedReplies("0", deep).last().second)
    }

    @Test fun invitesAndAddresses() {
        assertEquals("ABC123", PrivateNet.inviteIn("https://friends.example/join?code=ABC123"))
        assertEquals("XY", PrivateNet.inviteIn("friends.example/invite/XY"))
        assertNull(PrivateNet.inviteIn("friends.example"))
        assertEquals("friends.example", PrivateNet.hostOf("https://Friends.example/join?code=1"))
        assertEquals("friends.example:8443", PrivateNet.invitedHost("Friends.example:8443"))
        assertNull(PrivateNet.invitedHost("friends.example/join"))
        assertNull(PrivateNet.invitedHost("friends.example?code=1"))
        for (host in listOf(
            "friends.example@other.test", "other.test#friends.example", "other.test\\friends.example",
            "friends.example%40other.test", "friends.example\n.other.test", "friends.example:0", "friends.example:65536",
            "friends.example:+443", "friends.example:443:443", "127.01", "0x7f000001", "friends..example",
        )) {
            assertEquals(host, "", cleanHost(host))
            assertEquals(host, "", PrivateNet.hostOf(host))
            assertFalse(host, PrivateNet.canAdd(host))
            assertNull(host, PrivateNet.invitedHost(host))
        }
    }

    @Test fun privatePostsOnlyReachTheirOwnNetwork() {
        val p = Post("pn:$host:p1", Network.Private, "A", "@a", null, Epoch, "", host = host)
        val mine = Account(Network.Private, host, "@me", "t")
        val other = Account(Network.Private, "other.test", "@me", "t")
        val masto = Account(Network.Mastodon, "mastodon.social", "@me", "t")
        assertTrue(Social.canActOn(mine, p))
        assertFalse(Social.canActOn(other, p))
        assertFalse(Social.canActOn(masto, p))
        assertEquals(mine, Social.accountFor(p, listOf(masto, other, mine)))
    }
}

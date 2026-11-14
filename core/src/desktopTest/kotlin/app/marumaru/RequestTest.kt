package app.marumaru

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [request] reads answers as a stream: errors, size caps, other charsets and stalled bodies behave as before. */
class RequestTest {
    private lateinit var server: HttpServer
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @BeforeTest fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun route(path: String, code: Int, type: String, body: ByteArray, stallMs: Long = 0) = server.createContext(path) { x ->
            x.responseHeaders.add("Content-Type", type)
            x.sendResponseHeaders(code, if (stallMs > 0) 0 else body.size.toLong())
            x.responseBody.use { out ->
                if (stallMs > 0) { out.write(body.copyOf(4)); out.flush(); java.lang.Thread.sleep(stallMs) }
                out.write(body)
            }
        }
        route("/error", 401, "application/json", """{"error":"Invalid credentials"}""".toByteArray())
        route("/big", 200, "text/html", ByteArray(200_000) { 'a'.code.toByte() })
        route("/latin1", 200, "text/html; charset=ISO-8859-1", "café".toByteArray(Charsets.ISO_8859_1))
        route("/sjis", 200, "text/html; charset=Shift_JIS", "日本語".toByteArray(charset("Shift_JIS")))
        route("/utf8", 200, "application/json", """{"t":"日本語 ✓"}""".toByteArray())
        route("/stall", 200, "text/plain", "partial body".toByteArray(), stallMs = 4_000)
        server.start()
    }

    @AfterTest fun stop() = server.stop(0)

    @Test fun errorBodyKeepsServerMessage() = runBlocking {
        val e = assertFailsWith<HttpError> { call(Req("$base/error"), null) }
        assertEquals(401, e.code)
        assertEquals("Invalid credentials", e.message)
    }

    @Test fun maxBytesStopsAtCap() = runBlocking {
        val r = request(Req("$base/big").apply { maxBytes = 1_000 })
        assertEquals(1_000, r.body.length)
    }

    @Test fun otherCharsetsDecode() = runBlocking {
        assertEquals("café", request(Req("$base/latin1")).body)
        assertEquals("日本語", request(Req("$base/sjis")).body)
        assertEquals("日本語 ✓", call(Req("$base/utf8"), null)["t"].str)
    }

    @Test fun stalledBodyTimesOut() = runBlocking {
        val start = System.currentTimeMillis()
        assertFailsWith<Throwable> { request(Req("$base/stall").apply { timeoutMillis = 1_500 }) }
        assertTrue(System.currentTimeMillis() - start < 3_500, "a stalled body must fail at the request timeout, not hang")
    }
}

package app.marumaru

import app.marumaru.features.Discover
import app.marumaru.model.Network
import app.marumaru.net.FinalRequest
import app.marumaru.net.HttpError
import app.marumaru.net.Response
import app.marumaru.net.ResponseBody
import app.marumaru.net.ResponseTooLarge
import app.marumaru.net.readJson
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class DiscoveryLimitsTest {
    private fun response(text: String, code: Int = 200) =
        Response(code, FinalRequest("https://example.invalid"), ResponseBody(text)) { null }

    @Test fun limitUsesDecodedUtf8BytesAndReadsOneExtraByte() {
        val body = "\"🌊\""
        assertEquals(JsonPrimitive("🌊"), readJson(6) { cap ->
            assertEquals(7L, cap)
            response(body)
        })
        assertThrows(ResponseTooLarge::class.java) { readJson(5) { response(body) } }
    }

    @Test fun rejectOversizedSuccessAndErrorBeforeParsingEvenForAValidPrefix() {
        assertThrows(ResponseTooLarge::class.java) { readJson(2) { response("[] ") } }
        assertThrows(ResponseTooLarge::class.java) { readJson(2) { response("[{!", 500) } }
        val error = assertThrows(HttpError::class.java) { readJson(null) { cap ->
            assertNull(cap)
            response("{}", 503)
        } }
        assertEquals(503, error.code)
    }

    @Test fun invalidCapCannotOverflowThePlatformReadSize() {
        for (limit in listOf(-1L, Int.MAX_VALUE.toLong(), Long.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { readJson(limit) { error("Unexpected read") } }
        }
    }

    @Test fun withoutADirectoryCachedOnlyStillIncludesKnownLargeServers() {
        val (big, rest) = Discover.beyond(Network.Mastodon, null, cachedOnly = true)
        assertEquals(Discover.big(Network.Mastodon, null), big)
        assertTrue(rest.isEmpty())
    }
}

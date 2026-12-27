package app.marumaru

import app.marumaru.features.Social
import app.marumaru.net.HttpError
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test

class QuoteRetryTest {
    @Test fun onlyExplicitRejectionsAllowPostingTheQuoteAsALink() {
        assertTrue(Social.canRetryQuoteAsLink(HttpError(422, "", "Rejected")))
        for (code in listOf(408, 409, 429, 500, 503)) {
            assertFalse(Social.canRetryQuoteAsLink(HttpError(code, "", "Uncertain")))
        }
        assertFalse(Social.canRetryQuoteAsLink(SocketTimeoutException()))
        assertFalse(Social.canRetryQuoteAsLink(IllegalStateException("Malformed response")))
    }
}

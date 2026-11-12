package app.marumaru

import app.marumaru.res.*
import kotlin.test.Test
import kotlin.test.assertEquals

class UserTextTest {
    @Test fun statusCodesUseTheAppsOwnWords() {
        assertEquals(UserText.Str(Res.string.error_sign_in), HttpError(401, "", "x").userText)
        assertEquals(UserText.Str(Res.string.error_gone), HttpError(410, "", "x").userText)
        assertEquals(UserText.Str(Res.string.error_server), HttpError(503, "", "x").userText)
    }

    @Test fun readableServerTextIsShownAsIs() {
        assertEquals(UserText.Raw("Rate limited."), HttpError(400, "", "rate_limited").userText)
        assertEquals(UserText.Raw("Your account is suspended"), HttpError(403, "", "Your account is suspended").userText)
    }

    @Test fun rawJsonOrHtmlNeverShows() {
        assertEquals(UserText.Str(Res.string.error_refused), HttpError(400, "", "{\"error\":1}").userText)
        assertEquals(UserText.Str(Res.string.error_generic), RuntimeException("boom").userText)
    }

    @Test fun clientTextsPassThrough() = assertEquals("Sign in to Loops again.", IllegalStateException("Sign in to Loops again.").friendly)
}

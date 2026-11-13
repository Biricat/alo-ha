package app.marumaru

import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals

class MatrixRedirectTest {
    /** Trixnity reads the code and state from the redirect as a Url; the phone redirect's scheme has dots. */
    @Test fun phoneRedirectParses() {
        val u = Url(MatrixConfig.PHONE_REDIRECT + "?code=abc&state=xyz")
        assertEquals("abc", u.parameters["code"])
        assertEquals("xyz", u.parameters["state"])
    }
}

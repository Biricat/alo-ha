package app.marumaru

import androidx.test.platform.app.InstrumentationRegistry
import app.marumaru.config.Brand
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Manual check only. No account or posts. Downloads the model through the app's normal path. */
class TranslationRuntimeTest {
    @Test fun spanishToEnglish() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("translation") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.packageName == "${Brand.ID}.journey") { "Use the isolated journey build" }
        Bergamot.init(app)
        val result = runBlocking {
            Bergamot.translate(listOf("El océano es azul."), "es", "en").single()
        }
        assertTrue("Expected an English translation containing 'blue', received $result", result.contains("blue", ignoreCase = true))
    }
}

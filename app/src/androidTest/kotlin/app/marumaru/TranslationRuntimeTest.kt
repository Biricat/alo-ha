package app.marumaru

import androidx.test.platform.app.InstrumentationRegistry
import app.marumaru.config.Brand
import app.marumaru.features.Lang
import app.marumaru.platform.OnDevice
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
        OnDevice.init()
        val previous = Lang.target
        val result = try {
            Lang.target = "en"
            // The app's capability check loads the native engine in this fresh process.
            runBlocking { Lang.translate("El océano es azul.", "es") }
        } finally {
            Lang.target = previous
        }
        assertTrue("Expected an English translation containing 'blue', received $result", result.contains("blue", ignoreCase = true))
    }
}

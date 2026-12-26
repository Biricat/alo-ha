package app.marumaru

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.marumaru.ui.theme.contrast
import app.marumaru.ui.theme.primaryText
import app.marumaru.ui.theme.readableText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private val blue = Color(0xFF0095F6)

    @Test fun textOnTheMainColorReads() {
        listOf(blue, Color(0xFFF86B16), Color(0xFF0A3D91), Color(0xFFFFE066), Color.Black, Color.White).forEach { assertTrue("$it", contrast(it, it.readableText()) >= 4.5f) }
    }

    @Test fun theMainColorIsDeepenedOnWhiteOnly() {
        val light = lightColorScheme(primary = blue, background = Color.White, onBackground = Color.Black)
        assertTrue(contrast(light.primaryText, Color.White) >= 4.5f)
        assertEquals(blue, light.copy(background = Color(0xFF101010), onBackground = Color.White).primaryText)
    }
}

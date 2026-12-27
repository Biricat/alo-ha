package app.marumaru

import androidx.compose.ui.graphics.Color
import app.marumaru.ui.theme.contrast
import app.marumaru.ui.theme.readableOn
import app.marumaru.ui.theme.readableText
import app.marumaru.ui.theme.readableLabels
import app.marumaru.ui.theme.mainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private val blue = Color(0xFF0095F6)

    @Test fun textOnTheMainColorReads() {
        listOf(blue, Color(0xFFF86B16), Color(0xFF0A3D91), Color(0xFFFFE066), Color.Black, Color.White).forEach { assertTrue("$it", contrast(it, it.readableText()) >= 4.5f) }
    }

    @Test fun theMainColorIsDeepenedOnWhiteOnly() {
        assertTrue(contrast(blue.readableOn(Color.White, Color.Black), Color.White) >= 4.5f)
        assertEquals(blue, blue.readableOn(Color(0xFF101010), Color.White))
    }

    @Test fun intermediateColorsAlwaysHaveAnAccessibleForeground() {
        for (level in 0..255) {
            val gray = Color(level, level, level)
            assertTrue("Gray $level", contrast(gray, gray.readableText()) >= 4.5f)
        }
    }

    @Test fun textAndActiveMarksReadOnPagesAndPanels() {
        val schemes = listOf(
            LightScheme, DarkScheme, DarkScheme.copy(background = Color.Black),
            LightScheme.branded(0xFFFFF3EE, 0xFFFFE7DF, 0xFFFFDACA),
            DarkScheme.branded(0xFF10213C, 0xFF263A63, 0xFF354256),
        )
        for (base in schemes) {
            val c = base.readableLabels()
            for (bg in listOf(c.background, c.surfaceVariant, c.surfaceContainerHigh, c.surfaceContainerHighest)) {
                for (fg in listOf(c.onSurface, c.onSurfaceVariant, c.tertiary, c.error, c.mainText)) {
                    assertTrue("$fg on $bg", contrast(fg, bg) >= 4.5f)
                }
            }
            assertTrue(contrast(c.onError, c.error) >= 4.5f)
            assertTrue(contrast(c.mainText.readableText(), c.mainText) >= 3f)
        }
    }
}

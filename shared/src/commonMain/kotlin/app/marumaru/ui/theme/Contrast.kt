package app.marumaru.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** How well two colors tell apart, from 1 to 21 (WCAG); text needs 4.5. */
fun contrast(a: Color, b: Color): Float {
    val (x, y) = a.luminance() to b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

private val Navy = Color(0xFF192336)

/** Text for on top of this color: navy or white, whichever reads better. */
fun Color.readableText(): Color = if (contrast(this, Navy) >= contrast(this, Color.White)) Navy else Color.White

/** The main color as text or a thin icon on the background: itself where that reads well, else as much deeper (or lighter) as it takes. */
val ColorScheme.primaryText: Color
    get() = (0..20).firstNotNullOfOrNull { i -> lerp(primary, onBackground, i / 20f).takeIf { contrast(it, background) >= 4.5f } } ?: onBackground

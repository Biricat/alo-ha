package app.marumaru.ui.theme

import app.marumaru.config.Brand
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

/** This color as text or a thin icon on [background]: itself where that reads well, else as close to [ink] as it takes. */
fun Color.readableOn(background: Color, ink: Color): Color =
    (0..20).firstNotNullOfOrNull { i -> lerp(this, ink, i / 20f).takeIf { contrast(it, background) >= 4.5f } } ?: ink

/**
 * The app's main color ([Brand.primary]), for switches, checkboxes and what's active. Buttons, text buttons and chosen
 * pills aren't in it: they stay in the text color ([ColorScheme.primary]), white on dark and dark on light.
 */
val ColorScheme.main: Color get() = Brand.primary?.let { Color(it) } ?: primary

/** [main] as an icon or text on the background. */
val ColorScheme.mainText: Color get() = main.readableOn(background, onBackground)

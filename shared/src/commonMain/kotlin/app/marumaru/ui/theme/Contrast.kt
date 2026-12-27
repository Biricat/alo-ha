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

/** Text for on top of this color: prefer navy or white, with black for midtones where neither passes. */
fun Color.readableText(): Color {
    val preferred = if (contrast(this, Navy) >= contrast(this, Color.White)) Navy else Color.White
    return if (contrast(this, preferred) >= 4.5f) preferred else Color.Black
}

/** This color as text or a thin icon on [background]: itself where that reads well, else as close to [ink] as it takes. */
fun Color.readableOn(background: Color, ink: Color): Color =
    if (contrast(this, background) >= 4.5f) this
    else {
        val target = if (contrast(ink, background) >= 4.5f) ink else background.readableText()
        (1..20).firstNotNullOfOrNull { i -> lerp(this, target, i / 20f).takeIf { contrast(it, background) >= 4.5f } } ?: target
    }

/**
 * The app's main color ([Brand.primary]), for switches, checkboxes and what's active. Buttons, text buttons and chosen
 * pills aren't in it: they stay in the text color ([ColorScheme.primary]), white on dark and dark on light.
 */
val ColorScheme.main: Color get() = Brand.primary?.let { Color(it) } ?: primary

/** [main] as an icon or text on the background. */
val ColorScheme.mainText: Color get() = main.readableOn(surfaceContainerHighest, onSurface)

/** Match the selected chip to the text color, including in monochrome themes. */
internal fun ColorScheme.reactionFill(selected: Boolean) = if (selected) onSurface else surfaceContainerHigh

internal fun ColorScheme.postActionTint(accent: Color) = accent.readableOn(surfaceContainerHighest, onSurface)

/** Menus, pills and grouped settings use shades closer to the text than the page itself. */
internal fun ColorScheme.readableLabels(): ColorScheme {
    val panel = surfaceContainerHighest
    val ink = onSurface.readableOn(panel, panel.readableText())
    val errorInk = error.readableOn(panel, ink)
    return copy(
        onSurface = ink, onBackground = ink,
        onSurfaceVariant = onSurfaceVariant.readableOn(panel, ink),
        tertiary = tertiary.readableOn(panel, ink),
        error = errorInk, onError = errorInk.readableText(),
    )
}

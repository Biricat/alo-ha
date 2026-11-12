package app.marumaru

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// The app's theme, shared by Android, iOS and desktop.

private val Ink = Color(0xFFF3F5F7)
// #8A8A8A on #101010 is 5.7:1, above WCAG AA for small text (the old #777777 was 4.2:1).
private val Muted = Color(0xFF8A8A8A)
private val LinkBlue = Color(0xFF4CA4F5)

private val DarkScheme = darkColorScheme(
    background = Color(0xFF101010), surface = Color(0xFF101010), surfaceDim = Color(0xFF101010), surfaceBright = Color(0xFF1C1C1C),
    surfaceContainerLowest = Color(0xFF0A0A0A), surfaceContainerLow = Color(0xFF161616), surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF262626), surfaceVariant = Color(0xFF1E1E1E),
    onBackground = Ink, onSurface = Ink, onSurfaceVariant = Muted,
    primary = Ink, onPrimary = Color(0xFF101010), primaryContainer = Color(0xFF262626), onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color(0xFF101010), secondaryContainer = Color(0xFF262626), onSecondaryContainer = Ink,
    tertiary = LinkBlue, outline = Color(0xFF2A2A2A), outlineVariant = Color(0xFF1E1E1E), surfaceTint = Color.Transparent,
    error = Color(0xFFFF453A),
)

private val LightScheme = lightColorScheme(
    background = Color.White, surface = Color.White, surfaceDim = Color(0xFFF5F5F5), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF5F5F5), surfaceContainerHighest = Color(0xFFEDEDED), surfaceVariant = Color(0xFFF2F2F2),
    onBackground = Color.Black, onSurface = Color.Black, onSurfaceVariant = Color(0xFF6B6B6B), // 5.3:1 on white
    primary = Color.Black, onPrimary = Color.White, primaryContainer = Color(0xFFEDEDED), onPrimaryContainer = Color.Black,
    secondary = Color.Black, onSecondary = Color.White, secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF0095F6), outline = Color(0xFFE0E0E0), outlineVariant = Color(0xFFF0F0F0), surfaceTint = Color.Transparent,
)

/** Tighter, slightly heavier type than the Material defaults: 15sp body, semibold names. */
private fun premiumType(): Typography {
    val t = Typography()
    return t.copy(
        titleSmall = t.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, letterSpacing = 0.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
        labelMedium = t.labelMedium.copy(letterSpacing = 0.sp),
    )
}

@Composable
fun MaruMaruTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.AMOLED -> true
    }
    val scheme = when {
        mode == ThemeMode.AMOLED -> DarkScheme.copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color.Black, surfaceDim = Color.Black)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, typography = premiumType(), content = content)
}

/**
 * Switch colours with a visible thumb in every state. Material's defaults draw the off thumb in `outline`,
 * which this theme keeps very faint for borders, so it all but vanished on dark backgrounds.
 */
@Composable
fun switchColors(): androidx.compose.material3.SwitchColors {
    val c = MaterialTheme.colorScheme
    return androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = c.surface,
        checkedTrackColor = c.onSurface,
        checkedBorderColor = c.onSurface,
        uncheckedThumbColor = c.onSurfaceVariant,
        uncheckedTrackColor = c.surfaceContainerHighest,
        uncheckedBorderColor = c.onSurfaceVariant,
        disabledCheckedThumbColor = c.surface,
        disabledCheckedTrackColor = c.onSurface.copy(alpha = 0.38f),
        disabledCheckedBorderColor = c.onSurface.copy(alpha = 0.38f),
        disabledUncheckedThumbColor = c.onSurfaceVariant.copy(alpha = 0.6f),
        disabledUncheckedTrackColor = c.surfaceContainerHighest.copy(alpha = 0.6f),
        disabledUncheckedBorderColor = c.onSurfaceVariant.copy(alpha = 0.4f),
    )
}

/** Each network's colour. */
val Network.tint get() = androidx.compose.ui.graphics.Color(argb)

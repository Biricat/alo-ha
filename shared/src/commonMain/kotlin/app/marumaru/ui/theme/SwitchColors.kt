package app.marumaru.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Switch colours with a visible thumb in every state. Material's defaults draw the off thumb in `outline`,
 * which this theme keeps very faint for borders, so it all but vanished on dark backgrounds.
 */
@Composable
fun switchColors(): androidx.compose.material3.SwitchColors {
    val c = MaterialTheme.colorScheme
    return androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = c.mainText.readableText(),
        checkedTrackColor = c.mainText,
        checkedBorderColor = c.mainText,
        uncheckedThumbColor = c.onSurfaceVariant,
        uncheckedTrackColor = c.surfaceContainerHighest,
        uncheckedBorderColor = c.onSurfaceVariant,
        disabledCheckedThumbColor = c.surface,
        disabledCheckedTrackColor = c.main.copy(alpha = 0.38f),
        disabledCheckedBorderColor = c.main.copy(alpha = 0.38f),
        disabledUncheckedThumbColor = c.onSurfaceVariant.copy(alpha = 0.6f),
        disabledUncheckedTrackColor = c.surfaceContainerHighest.copy(alpha = 0.6f),
        disabledUncheckedBorderColor = c.onSurfaceVariant.copy(alpha = 0.4f),
    )
}

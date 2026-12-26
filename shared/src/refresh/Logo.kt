package app.marumaru.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.main
import app.marumaru.ui.theme.markHasColors
import kotlin.math.cos
import kotlin.math.sin

// The refresh animation of an app with a logo of its own (brand/icons/Mark.svg) and no animation (brand/refresh/Refresh.kt):
// the logo grows as you pull, then breathes and sways.

/** How long one round takes, in milliseconds. */
const val REFRESH_ROUND = 1100

@Composable
fun RefreshMark(pull: () -> Float, round: () -> Float, dark: Boolean, modifier: Modifier) = Icon(
    Ix.Mark, null,
    modifier.graphicsLayer {
        val turn = 6.2831853f * round()
        val size = 1f + 0.06f * sin(3.1415927f * pull().coerceIn(0f, 1f)) - 0.055f * (1f - cos(turn))
        scaleX = size
        scaleY = size
        rotationZ = 6f * sin(turn)
    },
    tint = if (markHasColors) Color.Unspecified else MaterialTheme.colorScheme.main,
)

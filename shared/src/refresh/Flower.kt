package app.marumaru.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

// Alo-ha's refresh animation: its flower opens as you pull, then turns, a ripple going round the petals.
// An app of its own has brand/refresh/Refresh.kt instead (docs/forking.md).

/** How long one round takes, in milliseconds. */
const val REFRESH_ROUND = 900
private const val Tau = (2 * PI).toFloat()

/**
 * The animation, in the logo's place. [pull] goes from 0 to 1 (a little past it when pulled further), and stays 1 while
 * refreshing. [round] goes from 0 to 1 again and again while refreshing, and is 0 before.
 */
@Composable
fun RefreshMark(pull: () -> Float, round: () -> Float, dark: Boolean, modifier: Modifier) {
    val petal = remember { petal() }
    Canvas(modifier) {
        val p = pull().coerceIn(0f, 1f)
        val time = round()
        // Two petal spacings land on the same silhouette. Keep all five petals attached during the pull.
        // A cancelled drag unwinds. After a refresh, finish forwards at the next petal instead.
        val steps = 2f * time
        val turn = if (time == 0f) 144f * p else 72f * (steps + (ceil(steps) - steps) * eased(1f - p))
        val tuck = if (time == 0f) 0.42f * sin(Tau * p / 2f) else 0f
        val ripple = eased(time * 12f) * eased((1f - time) * 12f) * p
        inHundred {
            val center = Offset(50f, 51f)
            drawCircle(FlowerBlue, 6.45f, center)
            repeat(5) { i ->
                val angle = i * Tau / 5f
                val fold = tuck * (0.6f + 0.4f * cos(angle - p * 5f))
                val crest = 0.5f + 0.5f * cos(Tau * time - angle)
                val wave = crest * crest * crest * ripple
                rotate(6f + i * 72f + turn, center) {
                    scale(1f - 0.6f * fold, 1f - fold + 0.14f * wave, Offset(50f, 43f)) {
                        drawPath(petal, Color(0f, 0.584314f - 0.19f * wave, 0.964706f))
                    }
                }
            }
        }
    }
}

private val FlowerBlue = Color(0xFF0095F6)

/** Same outline and pivot as the flower on the launcher. */
private fun petal() = Path().apply {
    moveTo(37.2f, 26.5f)
    cubicTo(33.7f, 17.3f, 40.4f, 9.5f, 49.25f, 9.5f)
    cubicTo(57.2f, 9.5f, 63f, 14.4f, 62.65f, 22.1f)
    cubicTo(62.2f, 32.9f, 52.65f, 38.45f, 44.6f, 40.75f)
    cubicTo(41.05f, 41.75f, 43.85f, 36.15f, 40.85f, 32.55f)
    quadraticTo(38.3f, 29.55f, 37.2f, 26.5f)
    close()
}

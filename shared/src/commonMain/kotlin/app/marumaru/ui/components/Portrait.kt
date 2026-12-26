package app.marumaru.ui.components

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.marumaru.avatar.PalGroup
import app.marumaru.avatar.PalPart
import app.marumaru.avatar.PalShape
import app.marumaru.avatar.palOf
import coil3.compose.AsyncImage

/**
 * Someone's profile picture: [url], or when they have none (or it can't be loaded) the character that belongs to [who],
 * their address ([app.marumaru.model.authorAddress]), so it's the same one everywhere. While a picture loads its place is
 * plain: a character that turns into a photo would look like two people.
 */
@Composable
fun Portrait(url: Any?, who: String, modifier: Modifier, description: String? = null) {
    // A picture can fail just because the phone was still getting online: asked for again before giving up on it.
    var tries by remember(url) { mutableIntStateOf(0) }
    var failed by remember(url) { mutableStateOf(false) }
    if (failed && tries < 2) LaunchedEffect(url, tries) { delay(if (tries == 0) 1_000 else 4_000); tries++; failed = false }
    if (url == null || url == "" || failed && tries == 2) Image(rememberVectorPainter(remember(who) { pal(who) }), description, modifier)
    else key(tries) {
        AsyncImage(
            url, description, modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentScale = ContentScale.Crop, onError = { failed = true },
        )
    }
}

/** Characters drawn lately; the same people come by again and again in a feed. Only touched while composing. */
private val drawn = HashMap<String, ImageVector>()

private fun pal(who: String): ImageVector {
    if (drawn.size > 300) drawn.clear()
    return drawn.getOrPut(who) {
        val p = palOf(who)
        ImageVector.Builder("Pal", 48.dp, 48.dp, 100f, 100f).apply {
            addPath(addPathNodes("M0 0H100V100H0Z"), fill = solid(p.background))
            p.parts.forEach { draw(it) }
        }.build()
    }
}

private fun solid(rgb: Int) = SolidColor(Color(0xff000000.toInt() or rgb))

private fun ImageVector.Builder.draw(part: PalPart) {
    when (part) {
        is PalShape -> addPath(
            addPathNodes(part.d), fill = part.fill?.let(::solid), stroke = part.stroke?.let(::solid), strokeLineWidth = part.width.toFloat(),
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
        is PalGroup -> {
            addGroup(
                rotate = part.turn.toFloat(), scaleX = part.scaleX.toFloat(), scaleY = part.scaleY.toFloat(),
                translationX = part.x.toFloat(), translationY = part.y.toFloat(), clipPathData = part.clip?.let { addPathNodes(it) }.orEmpty(),
            )
            part.parts.forEach { draw(it) }
            clearGroup()
        }
    }
}

package app.marumaru.ui.components

import app.marumaru.ui.platform.accountImage
import app.marumaru.ui.state.Pictures
import app.marumaru.model.authorAddress
import app.marumaru.model.Post
import app.marumaru.model.Person
import app.marumaru.model.Network
import app.marumaru.model.Account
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

/** Someone's profile picture, the only way one is drawn: theirs as last heard ([Pictures]), or [url] until something is. */
@Composable
fun Portrait(n: Network, handle: String, host: String, url: String?, modifier: Modifier, description: String? = null, via: String? = null) {
    val image = Pictures.of(n, handle, host, url)
    val model = if (n == Network.Private && !image.isNullOrBlank()) accountImage(image, host, via) else image
    Picture(model, authorAddress(n, handle, host), modifier, description)
}

@Composable
fun Portrait(p: Person, modifier: Modifier) = Portrait(p.network, p.handle, p.host, p.avatar, modifier, via = p.via)

@Composable
fun Portrait(p: Post, modifier: Modifier, description: String? = null) = Portrait(p.network, p.handle, p.host, p.avatar, modifier, description, p.via)

/** Yours, or a guest Pal before signing in. */
@Composable
fun Portrait(a: Account?, modifier: Modifier, description: String? = null) {
    if (a == null) Picture(null, "guest", modifier, description)
    else Portrait(a.network, a.handle, a.host, null, modifier, description, a.key)
}

/** A picture you've just picked for yourself, before it's saved. */
@Composable
fun PickedPortrait(file: Any, modifier: Modifier) = Picture(file, "", modifier, null)

/**
 * [url], or when there's none (or it can't be loaded) the character that belongs to [who], their address, so it's the same
 * one everywhere. While a picture loads its place is plain: a character that turns into a photo would look like two people.
 */
@Composable
private fun Picture(url: Any?, who: String, modifier: Modifier, description: String?) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url == null || url == "" || failed) Image(rememberVectorPainter(remember(who) { pal(who) }), description, modifier)
    else AsyncImage(
        url, description, modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentScale = ContentScale.Crop, onError = { failed = true },
    )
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

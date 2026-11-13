package app.marumaru

import org.jetbrains.compose.resources.stringResource

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.res.*
import coil3.compose.AsyncImage

// Small components with no view model: pictures, network marks, loading and empty rows.

/** A round profile picture, with the letter stand-in underneath for when there's none (or it hasn't loaded). */
@Composable
fun PersonPicture(url: Any?, name: String, key: String, modifier: Modifier) {
    Box(modifier.clip(CircleShape)) {
        LetterAvatar(name, key, Modifier.fillMaxSize())
        if (url != null) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Stand-in for a missing (or not yet loaded) profile picture: the name's first letter on a colour picked from the handle. */
@Composable
fun LetterAvatar(name: String, key: String, modifier: Modifier = Modifier) {
    val hue = ((key.hashCode() % 360) + 360) % 360
    Box(modifier.background(Color.hsl(hue.toFloat(), 0.45f, 0.42f)), contentAlignment = Alignment.Center) {
        val letter = name.trim().removePrefix("@").firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        androidx.compose.foundation.layout.BoxWithConstraints(contentAlignment = Alignment.Center) {
            Text(letter, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (maxWidth.value * 0.42f).sp, maxLines = 1)
        }
    }
}

@Composable
fun NetworkBadge(n: Network, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(16.dp)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .background(n.tint, CircleShape)
            .semantics { contentDescription = n.label },
        contentAlignment = Alignment.Center,
    ) { NetworkLogo(n, Modifier.size(10.dp), Color.White) }
}

/** Posts from Threads accounts, which reach the fediverse through ActivityPub. */
@Composable
fun ThreadsBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(16.dp).border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape).background(Color.Black, CircleShape)
            .describedAs(stringResource(Res.string.threads)),
        contentAlignment = Alignment.Center,
    ) { Icon(org.jetbrains.compose.resources.painterResource(Res.drawable.ic_net_threads), null, Modifier.size(10.dp), Color.White) }
}

/** The network's logo (Simple Icons, CC0). Nostr has no logo in any open icon set, so it gets the zap bolt. */
@Composable
fun NetworkLogo(n: Network, modifier: Modifier = Modifier, tint: Color = n.tint) {
    val res = when (n) {
        Network.Bluesky -> Res.drawable.ic_net_bluesky
        Network.Mastodon -> Res.drawable.ic_net_mastodon
        Network.Misskey -> Res.drawable.ic_net_misskey
        Network.Pixelfed -> Res.drawable.ic_net_pixelfed
        Network.Lemmy -> Res.drawable.ic_net_lemmy
        Network.PeerTube -> Res.drawable.ic_net_peertube
        Network.Loops -> Res.drawable.ic_net_loops
        Network.Private -> Ix.Lock
        Network.Nostr -> null
        Network.Friendica -> Res.drawable.ic_net_friendica
        Network.Hubzilla -> Res.drawable.ic_net_hubzilla
        Network.Matrix -> Res.drawable.ic_net_matrix
    }
    if (res == null) Icon(Ix.FlashBold.vec(), n.label, modifier, tint) else Icon(org.jetbrains.compose.resources.painterResource(res), n.label, modifier, tint)
}

/**
 * An empty or error message inside a list. EmptyScreen scrolls by itself, and a scrolling view inside a list's
 * item crashes Compose (infinite height), so lists use this instead.
 */
@Composable
fun EmptyItem(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.Text(text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null && onAction != null) androidx.compose.material3.OutlinedButton(onClick = onAction) { androidx.compose.material3.Text(action) }
    }
}

/** The one loading indicator: a small spinner, centred, instead of a bar across the screen. */
@Composable
fun Loading(modifier: Modifier = Modifier) {
    // Most loads finish within a second: only a slow one ever shows the spinner, so it doesn't flash.
    var slow by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_000); slow = true }
    Box(modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
        if (slow) CircularProgressIndicator(
            Modifier.size(22.dp).describedAs(stringResource(Res.string.loading)),
            strokeWidth = 2.dp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            trackColor = androidx.compose.ui.graphics.Color.Transparent,
        )
    }
}


/** The widest a column of posts gets; wider windows centre it, so lines stay readable. */
val ReadableWidth = 680.dp

/** [base] plus side padding that centres a [ReadableWidth] column in [width], so the whole width still scrolls. */
fun readablePadding(base: androidx.compose.foundation.layout.PaddingValues, width: androidx.compose.ui.unit.Dp): androidx.compose.foundation.layout.PaddingValues {
    val side = ((width - ReadableWidth) / 2).coerceAtLeast(0.dp)
    return androidx.compose.foundation.layout.PaddingValues(
        start = base.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) + side,
        top = base.calculateTopPadding(),
        end = base.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) + side,
        bottom = base.calculateBottomPadding(),
    )
}

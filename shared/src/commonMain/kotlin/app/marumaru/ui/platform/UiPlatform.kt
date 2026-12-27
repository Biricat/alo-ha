package app.marumaru.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.time.Instant

/** Opens the system's share sheet with [text]. */
@Composable
expect fun rememberShare(): (String) -> Unit

/** Hands a link straight to the system (an app or the browser), bypassing Alo-ha's own link handling. */
@Composable
expect fun rememberOpenExternally(): (String) -> Unit

/** Asks to post notifications where the system needs permission; [onResult] gets whether they're allowed. */
@Composable
expect fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit

/** Keeps the clock and signal icons readable: light on a dark app, dark on a light one, whatever the phone itself is set to. */
@Composable
expect fun SystemBars(mode: app.marumaru.model.ThemeMode)

/** The app's version name. */
@Composable
expect fun appVersion(): String

/** A video length or time left, minutes and seconds ("3:07"). */
expect fun durationLabel(seconds: Long): String

/** The time of day [t] happened ("14:05"), in the phone's time zone. */
expect fun clockLabel(t: Instant): String

/** The day [t] happened ("9 Nov"), in the phone's time zone. */
expect fun dayLabel(t: Instant): String

/** A picture from its file bytes (PNG, JPEG), or null when it can't be read. */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?

/** YouTube's own player for [id], playing at once. Used inline in posts and on the YouTube screen. */
@Composable
expect fun YoutubePlayer(id: String, modifier: Modifier)

/** HTML (Mastodon and friends) as styled text with tappable links (Android's AnnotatedString.fromHtml). */
expect fun htmlAnnotated(html: String, linkStyles: androidx.compose.ui.text.TextLinkStyles? = null): androidx.compose.ui.text.AnnotatedString

/** Whether the person has asked their phone for less motion. */
@Composable
internal expect fun systemReduceMotion(): Boolean

internal val LocalReduceMotion = androidx.compose.runtime.compositionLocalOf { false }

@Composable
fun reduceMotion(): Boolean = LocalReduceMotion.current

expect val iosNavigation: Boolean

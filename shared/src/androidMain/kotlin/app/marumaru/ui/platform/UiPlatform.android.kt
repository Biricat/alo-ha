package app.marumaru.ui.platform

import app.marumaru.config.Brand
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.text.format.DateFormat
import app.marumaru.platform.AppContext
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.time.Instant
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml

@Composable
actual fun rememberShare(): (String) -> Unit {
    val ctx = LocalContext.current
    return { text ->
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
        runCatching { ctx.startActivity(android.content.Intent.createChooser(send, null)) }
    }
}

@Composable
actual fun rememberOpenExternally(): (String) -> Unit {
    val ctx = LocalContext.current
    return { url -> runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } }
}

// Android 13+ asks for permission; before that notifications are simply allowed.
@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), onResult)
    return { if (android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) else onResult(true) }
}

@Composable
actual fun SystemBars(mode: app.marumaru.model.ThemeMode) {
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = when (mode) {
        app.marumaru.model.ThemeMode.System -> androidx.compose.foundation.isSystemInDarkTheme()
        app.marumaru.model.ThemeMode.Light -> false
        else -> true
    }
    androidx.compose.runtime.LaunchedEffect(view, dark) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
}

@Composable
actual fun appVersion(): String {
    val ctx = LocalContext.current
    return remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
}

actual fun durationLabel(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

actual fun clockLabel(t: Instant): String =
    DateFormat.getTimeFormat(AppContext.context).format(Date(t.toEpochMilliseconds()))

actual fun dayLabel(t: Instant): String {
    val locale = AppContext.context.resources.configuration.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMd")
    return SimpleDateFormat(pattern, locale).format(Date(t.toEpochMilliseconds()))
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) = androidx.compose.ui.viewinterop.AndroidView(
    factory = { ctx ->
        android.webkit.WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            webChromeClient = android.webkit.WebChromeClient()
            setBackgroundColor(android.graphics.Color.BLACK)
            // YouTube refuses embeds without a referrer (error 153), so the player is asked for with one.
            loadUrl("https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0", mapOf("Referer" to "https://${Brand.ID}/"))
        }
    },
    onRelease = { it.destroy() },
    modifier = modifier,
)

actual fun htmlAnnotated(html: String, linkStyles: androidx.compose.ui.text.TextLinkStyles?): androidx.compose.ui.text.AnnotatedString =
    AnnotatedString.fromHtml(html, linkStyles = linkStyles)

@Composable
internal actual fun systemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val key = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
    fun read() = android.provider.Settings.Global.getFloat(resolver, key, 1f) == 0f
    val still = remember(resolver) { androidx.compose.runtime.mutableStateOf(read()) }
    androidx.compose.runtime.DisposableEffect(resolver) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { still.value = read() }
        }
        resolver.registerContentObserver(android.provider.Settings.Global.getUriFor(key), false, observer)
        still.value = read()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return still.value
}

actual val iosNavigation = false

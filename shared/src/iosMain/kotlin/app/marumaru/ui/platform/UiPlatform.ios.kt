@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.ui.platform

import app.marumaru.config.Brand
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.viewinterop.UIKitView
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.addValue
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import kotlin.time.Instant

@Composable
actual fun rememberShare(): (String) -> Unit = { text ->
    UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(UIActivityViewController(listOf(text), null), true, null)
}

@Composable
actual fun rememberOpenExternally(): (String) -> Unit = { url ->
    NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any?>(), null) }
}

@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionBadge or UNAuthorizationOptionSound,
    ) { granted, _ -> platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { onResult(granted) } }
}

@Composable
actual fun SystemBars(mode: app.marumaru.model.ThemeMode) {
    // The whole window takes the style, so the keyboard and system sheets match too.
    val style = when (mode) {
        app.marumaru.model.ThemeMode.System -> platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
        app.marumaru.model.ThemeMode.Light -> platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleLight
        else -> platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleDark
    }
    androidx.compose.runtime.LaunchedEffect(style) {
        platform.UIKit.UIApplication.sharedApplication.windows.forEach { (it as? platform.UIKit.UIWindow)?.overrideUserInterfaceStyle = style }
    }
}

@Composable
actual fun appVersion(): String = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""

actual fun durationLabel(seconds: Long): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

private fun format(t: Instant, template: String) = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate(template) }
    .stringFromDate(NSDate.dateWithTimeIntervalSince1970(t.toEpochMilliseconds() / 1000.0))

actual fun clockLabel(t: Instant): String = format(t, "jm")

actual fun dayLabel(t: Instant): String = format(t, "MMMd")

actual fun decodeImage(bytes: ByteArray): ImageBitmap? =
    runCatching { org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

@Composable
actual fun YoutubePlayer(id: String, modifier: Modifier) = UIKitView(
    factory = {
        val config = WKWebViewConfiguration().apply { allowsInlineMediaPlayback = true; mediaTypesRequiringUserActionForPlayback = 0u }
        WKWebView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = config).apply {
            // YouTube refuses embeds without a referrer (error 153), so the player is asked for with one.
            val request = NSMutableURLRequest(uRL = NSURL.URLWithString("https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0")!!)
            request.addValue("https://${Brand.ID}/", forHTTPHeaderField = "Referer")
            loadRequest(request)
        }
    },
    modifier = modifier,
)

@Composable
internal actual fun systemReduceMotion(): Boolean {
    val still = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(platform.UIKit.UIAccessibilityIsReduceMotionEnabled())
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val center = platform.Foundation.NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification,
            null, platform.Foundation.NSOperationQueue.mainQueue,
        ) { still.value = platform.UIKit.UIAccessibilityIsReduceMotionEnabled() }
        still.value = platform.UIKit.UIAccessibilityIsReduceMotionEnabled()
        onDispose { center.removeObserver(observer) }
    }
    return still.value
}

actual val iosNavigation = true

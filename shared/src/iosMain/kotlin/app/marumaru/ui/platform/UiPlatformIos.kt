package app.marumaru

import androidx.compose.runtime.Composable
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter

@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionBadge or UNAuthorizationOptionSound,
    ) { granted, _ -> platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { onResult(granted) } }
}

actual fun appVersion(): String = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""

private fun format(epochMs: Long, template: String) = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate(template) }
    .stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))

actual fun clockLabel(epochMs: Long): String = format(epochMs, "HHmm")
actual fun dayLabel(epochMs: Long): String = format(epochMs, "dMMM")

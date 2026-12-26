@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.features.InboxCheck
import app.marumaru.model.AccountStore
import app.marumaru.platform.keyValues
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

/**
 * The timed check on iPhone (a background refresh, as often as iOS allows, at most every 15 minutes as on Android):
 * the inbox check shown as local notifications, and the comment rules.
 */
object IosBackground {
    const val TASK = "${Brand.ID}.inbox"
    private const val EVERY_SECONDS = 15.0 * 60
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Asks iOS for the next run. */
    fun schedule() {
        val r = BGAppRefreshTaskRequest(TASK)
        r.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(EVERY_SECONDS)
        runCatching { BGTaskScheduler.sharedScheduler.submitTaskRequest(r, null) }
    }

    fun cancel() = BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)

    /** One run: what's new on every account, and the comment rules; [done] when finished. */
    fun run(done: () -> Unit) {
        val notifications = keyValues("settings").getBoolean("notifications", false)
        val guard = CommentGuard.rules() != null
        if (notifications || guard) schedule()
        scope.launch {
            if (notifications) runCatching { InboxCheck.run { a, n -> show(n.id, InboxCheck.title(a, n), n.text.ifBlank { a.handle }) } }
            if (guard) runCatching {
                val store = AccountStore()
                var accounts = store.load()
                CommentGuard.run(accounts) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) }
            }
            done()
        }
    }

    private fun show(id: String, title: String, text: String) {
        val c = UNMutableNotificationContent()
        c.setTitle(title)
        c.setBody(text)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, c, null), null)
    }
}

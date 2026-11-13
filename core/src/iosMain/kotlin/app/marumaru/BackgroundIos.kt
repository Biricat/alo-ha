package app.marumaru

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
 * The timed check on iPhone (BGAppRefreshTask, as often as iOS allows): each account's [InboxCheck], shown as local
 * notifications. It's the fallback where push isn't set up and for networks without push.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
object IosBackground {
    const val TASK = "app.marumaru.inbox"
    private const val EVERY_SECONDS = 15.0 * 60
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Asks iOS for the next run. */
    fun schedule() {
        val r = BGAppRefreshTaskRequest(TASK)
        r.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(EVERY_SECONDS)
        runCatching { BGTaskScheduler.sharedScheduler.submitTaskRequest(r, null) }
    }

    /** One run: checks every account and shows what's new; [done] when finished. */
    fun run(done: () -> Unit) {
        schedule()
        scope.launch {
            if (Session.store == null) Session.store = AccountStore(IosAccountVault())
            for (a in Session.store!!.accounts.value) {
                runCatching { InboxCheck.fresh(a) }.getOrNull()?.take(5)?.forEach { n -> show(n.id, n.who?.name ?: a.network.label, n.text.ifBlank { a.handle }) }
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

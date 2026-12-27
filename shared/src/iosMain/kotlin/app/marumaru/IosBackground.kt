@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.marumaru

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.marumaru.config.Brand
import app.marumaru.features.PrivatePush
import app.marumaru.ui.state.Background
import app.marumaru.ui.state.pollingPlan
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

    var openInbox by mutableStateOf<String?>(null)

    fun installPush(register: () -> Unit, unregister: () -> Unit) {
        if (!Brand.FCM) return
        Background.push = { on ->
            if (on) register() else {
                unregister()
                scope.launch { PrivatePush.remove() }
            }
        }
        Background.disconnectPush = { account ->
            if (PrivatePush.owns(account)) scope.launch { PrivatePush.remove(account) }
        }
    }

    fun pushEnabled() = PrivatePush.enabled()
    fun registered(fid: String) {
        scope.launch { runCatching { PrivatePush.sync(fid, "ios") } }
    }

    /** A remote wake and a timed check use the same filters and cursor. */
    private suspend fun checkInbox(wake: Boolean) {
        InboxCheck.run(wake) { a, n ->
            if (!keyValues("settings").getBoolean("notifications", false) || (wake && !pushEnabled())) return@run
            if (AccountStore().load().none { it.key == a.key && it.token == a.token }) return@run
            val (title, text) = InboxCheck.preview(a, n)
            show(app.marumaru.features.InboxTarget.id(a, n), title, text)
        }
    }

    fun wakeInbox(done: () -> Unit) {
        scope.launch {
            try { if (pushEnabled()) checkInbox(true) } catch (_: Exception) {
                // Offline delivery falls back to the next scheduled check.
            } finally { done() }
        }
    }

    /** Asks iOS for the next run. */
    fun schedule() {
        val r = BGAppRefreshTaskRequest(TASK)
        r.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(EVERY_SECONDS)
        runCatching { BGTaskScheduler.sharedScheduler.submitTaskRequest(r, null) }
    }

    fun cancel() = BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)

    /** One run: what's new on every account, and the comment rules; [done] when finished. */
    fun run(done: () -> Unit) {
        scope.launch {
            try {
                val store = AccountStore()
                var accounts = store.load()
                val plan = pollingPlan(
                    accounts.map { it.network },
                    Brand.NOTIFICATIONS && keyValues("settings").getBoolean("notifications", false),
                    CommentGuard.rules() != null,
                )
                if (plan.inbox || plan.guardOnly) schedule()
                if (plan.inbox) runCatching { checkInbox(false) }
                else if (plan.guardOnly) runCatching {
                    CommentGuard.run(accounts) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) }
                }
            } finally { done() }
        }
    }

    fun clearAlerts(account: app.marumaru.model.Account) {
        val prefix = app.marumaru.features.InboxTarget.prefix(account)
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.getDeliveredNotificationsWithCompletionHandler { delivered ->
            val ids = delivered.orEmpty().filterIsInstance<platform.UserNotifications.UNNotification>()
                .map { it.request.identifier }.filter { it.startsWith(prefix) }
            if (ids.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(ids)
        }
        center.getPendingNotificationRequestsWithCompletionHandler { requests ->
            val ids = requests.orEmpty().filterIsInstance<UNNotificationRequest>()
                .map { it.identifier }.filter { it.startsWith(prefix) }
            if (ids.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(ids)
        }
    }

    private fun show(id: String, title: String, text: String) {
        val c = UNMutableNotificationContent()
        c.setCategoryIdentifier("inbox")
        c.setTitle(title)
        c.setBody(text)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, c, null), null)
    }
}

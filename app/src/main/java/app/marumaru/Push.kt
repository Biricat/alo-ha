// Package app.marumaru, not a folder's: WorkManager keeps the worker's class name in its saved schedule, so
// moving the worker would leave the scheduled check unable to start.
package app.marumaru

import app.marumaru.R
import app.marumaru.MainActivity
import app.marumaru.features.Social
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.FilterSpec
import app.marumaru.model.Notice
import app.marumaru.net.Web
import app.marumaru.net.json
import app.marumaru.net.post
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Notifications without a push server: every 15 minutes (Android's minimum), checks each account's notifications
 * and shows the new ones. shortcut: polling, not real push; UnifiedPush/Web Push would be instant but needs a distributor.
 */
class InboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = AccountStore(applicationContext)
        var accounts = store.load()
        val seen = applicationContext.getSharedPreferences("push", Context.MODE_PRIVATE)
        // Blocks and mutes (yours and your accounts') apply to phone notifications too.
        val filter = applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE).getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        for (a in accounts) {
            val notices = runCatching {
                withContext(Dispatchers.IO) {
                    Social.notifications(a, renewed = { renewed -> accounts = accounts.map { if (it.key == renewed.key) renewed else it }; store.save(accounts) })
                }
            }.getOrNull() ?: continue
            val since = seen.getLong(a.key, -1)
            val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: continue
            // The first run only records where we are, so installing doesn't flood the shade.
            val fresh = if (since >= 0) notices.filter { it.at.toEpochMilliseconds() > since } else emptyList()
            val removed = runCatching { CommentGuard.check(applicationContext, a, fresh) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) } }.getOrDefault(emptySet())
            fresh.filter { it.post?.id !in removed && !filter.hidesNotice(it) }.take(5).forEach { show(a, it) }
            seen.edit { putLong(a.key, maxOf(newest, since)) }
        }
        return Result.success()
    }

    private fun show(a: Account, n: Notice) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("tab", "inbox"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = (n.who?.name ?: a.network.label) + " · " + n.kind.label.lowercase()
        NotificationManagerCompat.from(ctx).notify(
            n.id.hashCode(),
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_ix_notification_bold)
                .setContentTitle(title)
                .setContentText(n.text.ifBlank { a.handle })
                .setSubText(a.handle)
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setGroup(a.key)
                .build(),
        )
    }

    companion object {
        const val CHANNEL = "inbox"
        private const val WORK = "inbox-check"

        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (!on) return run { wm.cancelUniqueWork(WORK) }
            ctx.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Notifications from your accounts", NotificationManager.IMPORTANCE_DEFAULT))
            wm.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<InboxWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}

// Package app.marumaru, not a folder's: WorkManager keeps the worker's class name in its saved schedule, so
// moving the worker would leave the scheduled check unable to start.
package app.marumaru

import app.marumaru.features.InboxCheck
import app.marumaru.features.InboxTarget
import app.marumaru.features.PrivatePush
import app.marumaru.platform.keyValues
import app.marumaru.model.Account
import app.marumaru.model.AccountStorageUnavailable
import app.marumaru.model.AccountStore
import app.marumaru.model.Notice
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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** The inbox check ([InboxCheck]) every 15 minutes (Android's minimum), shown as Android notifications. */
class InboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val wake = inputData.getBoolean("privateWake", false)
        if (!keyValues("settings").getBoolean("notifications", false)) return Result.success()
        try {
            InboxCheck.run(wake) { a, n ->
                if (keyValues("settings").getBoolean("notifications", false) &&
                    (!wake || PrivatePush.enabled()) &&
                    AccountStore().load().any { it.key == a.key && it.token == a.token }) show(a, n)
            }
        } catch (_: AccountStorageUnavailable) {
            // Retry a temporary lock once. The periodic check can pick up a missed wake later.
            if (runAttemptCount == 0) return Result.retry()
        }
        return Result.success()
    }

    private fun show(a: Account, n: Notice) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val target = InboxTarget.id(a, n)
        // Extras alone do not distinguish PendingIntents. A separate action keeps every tap distinct.
        val intent = Intent(ctx, MainActivity::class.java)
            .setAction("inbox.$target")
            .putExtra("tab", "inbox")
            .putExtra("target", target)
        val open = PendingIntent.getActivity(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val redacted = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.marumaru.config.Brand.NAME)
            .build()
        val privateAccount = PrivatePush.owns(a)
        val (title, text) = InboxCheck.preview(a, n)
        NotificationManagerCompat.from(ctx).notify(
            target, 0,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(redacted)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(a.handle.takeUnless { privateAccount })
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setGroup(if (privateAccount) "private" else a.key)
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

package app.marumaru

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Checks accounts' notifications every 15 minutes (Android's minimum) and shows the new ones. */
class InboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val accounts = accountStore(applicationContext).accounts.value
        for (a in accounts) {
            val fresh = runCatching { withContext(Dispatchers.IO) { InboxCheck.fresh(a) } }.getOrNull() ?: continue
            fresh.take(5).forEach { show(a, it) }
        }
        return Result.success()
    }

    private suspend fun show(a: Account, n: Notice) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("tab", "inbox"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = (n.who?.name ?: a.network.label) + " · " + org.jetbrains.compose.resources.getString(n.kind.res).lowercase()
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

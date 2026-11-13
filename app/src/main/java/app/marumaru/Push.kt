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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Checks accounts' notifications and shows the new ones: every 15 minutes (Android's minimum), and at once when an
 * account's server pushes a wake-up through UnifiedPush ([UpService]), for that account only.
 */
class InboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = accountStore(applicationContext)
        val accounts = store.accounts.value
        val seen = applicationContext.getSharedPreferences("push", Context.MODE_PRIVATE)
        // Blocks and mutes (yours and your accounts') apply to phone notifications too.
        val filter = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        val only = inputData.getString(ACCOUNT)
        for (a in accounts) {
            if (only != null && a.key != only) continue
            val notices = runCatching {
                withContext(Dispatchers.IO) {
                    Social.notifications(a)
                }
            }.getOrNull() ?: continue
            val since = seen.getLong(a.key, -1)
            val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: continue
            // The first run only records where we are, so installing doesn't flood the shade.
            val fresh = if (since >= 0) notices.filter { it.at.toEpochMilliseconds() > since } else emptyList()
            val removed = runCatching { CommentGuard.check(a, fresh) }.getOrDefault(emptySet())
            fresh.filter { it.post?.id !in removed && !filter.hidesNotice(it) }.take(5).forEach { show(a, it) }
            seen.edit { putLong(a.key, maxOf(newest, since)) }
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
        private const val ACCOUNT = "account"

        /** Checks [account] now (a push woke the app). */
        fun checkNow(ctx: Context, account: String) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "$WORK-$account", androidx.work.ExistingWorkPolicy.REPLACE,
                androidx.work.OneTimeWorkRequestBuilder<InboxWorker>()
                    .setInputData(androidx.work.workDataOf(ACCOUNT to account))
                    .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }

        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            UpPush.sync(ctx, on)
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

/**
 * UnifiedPush, one registration per account whose server can push (so a wake-up checks only that account). The timed
 * check stays as a fallback: not every push arrives, and notification ids keep the two from showing anything twice.
 */
object UpPush {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("unifiedpush", Context.MODE_PRIVATE)

    /** Registers every account that can push (when [on]) and unregisters the rest, including removed accounts. */
    fun sync(ctx: Context, on: Boolean) {
        val accounts = accountStore(ctx).accounts.value.filter { it.network.client.push != null && it.network.client.capabilities(it).canWrite }
        val registered = prefs(ctx).getStringSet("instances", emptySet()).orEmpty()
        val keep = if (on) accounts.mapTo(HashSet()) { it.key } else emptySet()
        (registered - keep).forEach { org.unifiedpush.android.connector.UnifiedPush.unregister(ctx, it) }
        prefs(ctx).edit { putStringSet("instances", registered intersect keep) }
        if (keep.isEmpty()) return
        org.unifiedpush.android.connector.UnifiedPush.tryUseCurrentOrDefaultDistributor(ctx) { ok ->
            if (!ok) return@tryUseCurrentOrDefaultDistributor
            keep.forEach { org.unifiedpush.android.connector.UnifiedPush.register(ctx, it) }
            prefs(ctx).edit { putStringSet("instances", keep) }
        }
    }

    internal fun endpoint(ctx: Context, account: String) = prefs(ctx).getString("endpoint:$account", null)
    internal fun keepEndpoint(ctx: Context, account: String, url: String?) = prefs(ctx).edit { if (url == null) remove("endpoint:$account") else putString("endpoint:$account", url) }
}

/** The distributor's messages: a new endpoint goes to the account's server; a push starts that account's check. */
class UpService : org.unifiedpush.android.connector.PushService() {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    private fun account(key: String) = accountStore(applicationContext).accounts.value.firstOrNull { it.key == key }

    override fun onNewEndpoint(endpoint: org.unifiedpush.android.connector.data.PushEndpoint, instance: String) {
        val a = account(instance) ?: return
        val keys = endpoint.pubKeySet ?: return
        scope.launch {
            // An older sign-in without push permission is refused; its timed check carries on.
            runCatching { a.network.client.push?.subscribe(a, endpoint.url, PushKeys(keys.pubKey, keys.auth)) }
                .onSuccess { UpPush.keepEndpoint(applicationContext, instance, endpoint.url) }
        }
    }

    override fun onMessage(message: org.unifiedpush.android.connector.data.PushMessage, instance: String) = InboxWorker.checkNow(applicationContext, instance)

    override fun onUnregistered(instance: String) {
        val a = account(instance)
        val url = UpPush.endpoint(applicationContext, instance)
        UpPush.keepEndpoint(applicationContext, instance, null)
        if (a != null && url != null) scope.launch { runCatching { a.network.client.push?.unsubscribe(a, url) } }
    }

    override fun onRegistrationFailed(reason: org.unifiedpush.android.connector.FailedReason, instance: String) {}
}

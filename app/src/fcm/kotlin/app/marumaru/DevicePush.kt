package app.marumaru

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import app.marumaru.features.PrivatePush
import app.marumaru.ui.state.Background
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.*

internal object DevicePush {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun install(context: Context) {
        Background.push = { on ->
            if (on && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                FirebaseMessaging.getInstance().register()
            } else {
                WorkManager.getInstance(context).cancelUniqueWork("private-registration")
                FirebaseMessaging.getInstance().unregister()
                scope.launch { PrivatePush.remove() }
            }
        }
        Background.disconnectPush = { account ->
            if (PrivatePush.owns(account)) scope.launch { PrivatePush.remove(account) }
        }
    }

    fun register(context: Context, fid: String) {
        val request = OneTimeWorkRequestBuilder<RegisterInboxWorker>().setConstraints(network)
            .setInputData(workDataOf("fid" to fid)).build()
        WorkManager.getInstance(context).enqueueUniqueWork("private-registration", ExistingWorkPolicy.REPLACE, request)
    }

    fun wake(context: Context) {
        val request = OneTimeWorkRequestBuilder<InboxWorker>().setConstraints(network)
            .setInputData(workDataOf("privateWake" to true))
        // Older Android needs a foreground-service notification for expedited work.
        if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork("private-inbox", ExistingWorkPolicy.APPEND_OR_REPLACE, request.build())
    }
}

class InboxMessagingService : FirebaseMessagingService() {
    override fun onRegistered(fid: String) {
        if (PrivatePush.enabled()) DevicePush.register(this, fid)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["inbox"] == "1" && PrivatePush.enabled()) DevicePush.wake(this)
    }
}

class RegisterInboxWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val fid = inputData.getString("fid") ?: return Result.failure()
        val ok = runCatching { PrivatePush.sync(fid, "android") }.getOrDefault(false)
        return if (ok) Result.success() else if (runAttemptCount < 5) Result.retry() else Result.failure()
    }
}

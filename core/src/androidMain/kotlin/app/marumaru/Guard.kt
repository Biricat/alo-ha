// Package app.marumaru, not a folder's: WorkManager keeps the worker's class name in its saved schedule, so
// moving the worker would leave the scheduled check unable to start.
package app.marumaru

import app.marumaru.model.AccountStore
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

private const val WORK = "comment-guard"

/** Runs [GuardWorker] every 15 minutes (Android's minimum) when the inbox is off. */
fun CommentGuard.schedule(ctx: Context, enabled: Boolean) {
    val wm = WorkManager.getInstance(ctx)
    if (!enabled) return run { wm.cancelUniqueWork(WORK) }
    wm.enqueueUniquePeriodicWork(
        WORK, ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<GuardWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build(),
    )
}

class GuardWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = AccountStore()
        var accounts = store.load()
        CommentGuard.run(accounts) { r -> accounts = accounts.map { if (it.key == r.key) r else it }; store.save(accounts) }
        return Result.success()
    }
}

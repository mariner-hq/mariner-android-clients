package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * WorkManager queue using unique work per server/account/item/download. Work
 * input contains only non-secret identifiers and no session credentials.
 */
class WorkManagerDownloadQueue(private val scheduler: DownloadWorkScheduler) : DownloadWorkQueue {
    constructor(workManager: WorkManager) : this(WorkManagerDownloadScheduler(workManager))

    override fun enqueue(request: DownloadWorkRequest): UUID = scheduler.enqueueUnique(
        name = request.uniqueWorkName,
        policy = ExistingWorkPolicy.KEEP,
        request = buildWorkRequest(request)
    )

    override fun retry(request: DownloadWorkRequest): UUID = scheduler.enqueueUnique(
        name = request.uniqueWorkName,
        policy = ExistingWorkPolicy.REPLACE,
        request = buildWorkRequest(request)
    )

    override fun cancel(serverKey: String, accountId: String, itemId: String, downloadId: String) {
        scheduler.cancelUnique(
            DownloadWorkIdentity.uniqueWorkName(serverKey, accountId, itemId, downloadId)
        )
    }

    override fun cancelAccount(serverKey: String, accountId: String) {
        scheduler.cancelByTag(DownloadWorkIdentity.accountTag(serverKey, accountId))
    }

    override fun pruneFinishedWork() {
        scheduler.prune()
    }

    internal fun buildWorkRequest(request: DownloadWorkRequest): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
            .setInputData(request.toWorkData())
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                TimeUnit.SECONDS
            )
            .addTag(request.accountTag)
            .addTag(request.itemTag)
            .build()

    companion object {
        const val BACKOFF_SECONDS: Long = 10L

        fun fromContext(context: Context): WorkManagerDownloadQueue =
            WorkManagerDownloadQueue(WorkManager.getInstance(context))
    }
}

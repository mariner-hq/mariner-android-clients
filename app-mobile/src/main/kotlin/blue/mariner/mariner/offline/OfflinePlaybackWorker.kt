package blue.mariner.mariner.offline

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import blue.mariner.mariner.core.offline.DownloadWorkIdentity
import blue.mariner.mariner.core.offline.DownloadWorkScheduler
import dagger.hilt.android.EntryPointAccessors

private const val SERVER = "server"
private const val ACCOUNT = "account"
private const val REFRESH = "refresh"
private const val ITEM = "item"

class OfflinePlaybackWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val server = inputData.getString(SERVER) ?: return Result.failure()
        val account = inputData.getString(ACCOUNT) ?: return Result.failure()
        val sync = EntryPointAccessors.fromApplication(
            applicationContext,
            OfflineRuntimeEntryPoint::class.java
        ).offlinePlaybackSync()
        val retry = sync.run(
            OfflineAccountKey(server, account),
            inputData.getBoolean(REFRESH, false),
            inputData.getString(ITEM)
        )
        return if (retry) Result.retry() else Result.success()
    }
}

class OfflinePlaybackWork(private val scheduler: DownloadWorkScheduler) {
    fun enqueue(key: OfflineAccountKey, refresh: Boolean = false, itemId: String? = null) {
        val tag = DownloadWorkIdentity.accountTag(key.serverKey, key.accountId)
        val scope =
            itemId?.let { DownloadWorkIdentity.itemTag(key.serverKey, key.accountId, it) } ?: tag
        val request = OneTimeWorkRequestBuilder<OfflinePlaybackWorker>()
            .setInputData(
                workDataOf(
                    SERVER to key.serverKey,
                    ACCOUNT to key.accountId,
                    REFRESH to refresh,
                    ITEM to itemId
                )
            )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .addTag(tag)
            .build()
        // A save can race the last empty read. Append a wake-up without cancelling a PUT.
        scheduler.enqueueUnique(
            "playback-${if (refresh) "refresh" else "send"}-$scope",
            if (refresh) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}

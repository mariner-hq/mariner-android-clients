package blue.mariner.mariner.core.offline

import java.util.UUID

/**
 * App-facing coordination between the WorkManager queue and the account-scoped
 * repository for enqueue, cancel, sign-out purge and launch restore.
 *
 * Sign-out and launch restore purge local copies only and never call
 * [OfflineRemoteDownloadCleaner]; the remote cleaner is reserved for explicit
 * user-initiated item deletion.
 */
class OfflineDownloadCoordinator(
    private val repository: OfflineDownloadRepository,
    private val queue: DownloadWorkQueue,
    private val remoteCleaner: OfflineRemoteDownloadCleaner? = null
) {
    suspend fun enqueue(request: DownloadWorkRequest): UUID = queue.enqueue(request)

    suspend fun retry(request: DownloadWorkRequest): UUID {
        repository.updateLocalState(
            request.serverKey,
            request.accountId,
            request.itemId,
            DownloadLocalState.QUEUED,
            error = ""
        )
        return queue.retry(request)
    }

    fun cancel(serverKey: String, accountId: String, itemId: String, downloadId: String) {
        queue.cancel(serverKey, accountId, itemId, downloadId)
    }

    suspend fun deleteDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String
    ): OfflineDeleteOutcome {
        queue.cancel(serverKey, accountId, itemId, downloadId)
        return repository.deleteDownload(serverKey, accountId, itemId, remoteCleaner)
    }

    suspend fun signOutPurge(serverKey: String, accountId: String): OfflinePurgeOutcome {
        queue.cancelAccount(serverKey, accountId)
        return repository.purgeAccount(serverKey, accountId)
    }

    suspend fun retryPendingDeletions(): OfflineRetrySummary =
        repository.retryPendingDeletions(remoteCleaner)

    suspend fun restoreLocalCatalogue(serverKey: String, accountId: String): OfflineRestoreResult =
        repository.restoreLocalCatalogue(serverKey, accountId)
}

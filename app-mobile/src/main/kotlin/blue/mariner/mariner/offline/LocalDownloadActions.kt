package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.OfflineDownloadErrorCodes
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.session.SessionGateway

/**
 * Local transfer retry and cancel actions for server READY download rows.
 * These actions never call the server and preserve committed READY files.
 */
internal class LocalDownloadActions(
    private val sessionGateway: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val queue: DownloadWorkQueue,
    private val clock: () -> Long
) {
    suspend fun retryLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return failure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (!isActive(key)) return unauthorized()
        if (downloadId.isBlank()) {
            return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        val row = repository.findItem(key.serverKey, key.accountId, itemId)
            ?: return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND)
        if (row.downloadId != downloadId) {
            return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND)
        }
        if (row.serverStatus != DownloadServerStatus.READY) {
            return failure(OfflineDownloadLocalErrorCodes.SERVER_NOT_READY)
        }
        if (row.localState == DownloadLocalState.DELETING || row.deletionRequestedAt != null) {
            return failure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
        if (row.localState == DownloadLocalState.READY) {
            val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, itemId)
            if (copy != null) {
                queue.cancel(key.serverKey, key.accountId, itemId, downloadId)
                return OfflineDownloadActionOutcome.Success(row)
            }
        }
        val expired = row.expiresAt?.let { it <= clock() } == true
        if (expired) {
            queue.cancel(key.serverKey, key.accountId, itemId, downloadId)
            val latest = repository.updateLocalState(
                key.serverKey,
                key.accountId,
                itemId,
                DownloadLocalState.EXPIRED,
                error = ERROR_EXPIRED,
                expectedDownloadId = downloadId
            ) ?: return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
            return OfflineDownloadActionOutcome.Success(latest)
        }
        val request = DownloadWorkRequest(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = itemId,
            downloadId = downloadId,
            container = row.container
        )
        val queued = if (row.localState != DownloadLocalState.QUEUED || row.error.isNotEmpty()) {
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                itemId,
                DownloadLocalState.QUEUED,
                error = "",
                expectedDownloadId = downloadId
            ) ?: return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        } else {
            row
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        val workId = queue.retry(request)
        val latest = repository.findItem(key.serverKey, key.accountId, itemId) ?: queued
        return OfflineDownloadActionOutcome.Success(latest, workId)
    }

    suspend fun cancelLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return failure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (!isActive(key)) return unauthorized()
        if (downloadId.isBlank()) {
            return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        val row = repository.findItem(key.serverKey, key.accountId, itemId)
            ?: return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND)
        if (row.downloadId != downloadId) {
            return failure(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND)
        }
        val committedCopy = row.localState == DownloadLocalState.READY &&
            repository.lookupLocalCopy(key.serverKey, key.accountId, itemId) != null
        queue.cancel(key.serverKey, key.accountId, itemId, downloadId)
        if (committedCopy) {
            return OfflineDownloadActionOutcome.Success(row)
        }
        val latest = repository.updateLocalState(
            key.serverKey,
            key.accountId,
            itemId,
            DownloadLocalState.FAILED,
            error = OfflineDownloadErrorCodes.CANCELLED,
            expectedDownloadId = downloadId
        ) ?: return failure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        return OfflineDownloadActionOutcome.Success(latest)
    }

    private fun isActive(key: OfflineAccountKey): Boolean = OfflineAccountIdentity.matches(
        sessionGateway.session.value,
        key.serverKey,
        key.accountId
    )

    private fun failure(code: String): OfflineDownloadActionOutcome =
        OfflineDownloadActionOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun unauthorized(): OfflineDownloadActionOutcome = OfflineDownloadActionOutcome.Failure(
        OfflineDownloadFailure.Api(MarinerError.Unauthorized())
    )

    private companion object {
        const val ERROR_EXPIRED = "expired"
    }
}

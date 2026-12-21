package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository

/** Reconciles a fetched server download list with local rows, files and work. */
internal class OfflineDownloadSync(
    private val repository: OfflineDownloadRepository,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
    private val clock: () -> Long
) {
    suspend fun sync(
        key: OfflineAccountKey,
        metadataList: List<OfflineDownloadMetadata>
    ): OfflineSyncResult {
        val existingRows = repository.listDownloads(key.serverKey, key.accountId)
        val existingByItem = existingRows.associateBy { it.itemId }
        val now = clock()
        var upserted = 0
        var enqueued = 0
        var cancelledWork = 0
        var removedStale = 0
        val serverItemIds = metadataList.map { it.itemId }.toSet()
        for (metadata in metadataList) {
            val existing = existingByItem[metadata.itemId]
            val row = repository.upsertServerDownload(metadata)
            upserted++
            if (
                existing != null &&
                existing.downloadId.isNotBlank() &&
                existing.downloadId != metadata.downloadId
            ) {
                queue.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    existing.downloadId
                )
                cancelledWork++
            }
            val request = DownloadWorkRequest(
                serverKey = key.serverKey,
                accountId = key.accountId,
                itemId = metadata.itemId,
                downloadId = metadata.downloadId,
                container = metadata.container
            )
            val expired = metadata.expiresAt?.let { it <= now } == true
            when {
                row.localState == DownloadLocalState.DELETING ||
                    row.deletionRequestedAt != null -> {
                    queue.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
                    cancelledWork++
                }
                metadata.serverStatus == DownloadServerStatus.READY && !expired -> {
                    val scheduled = reconcileReadyDownload(key, metadata, request)
                    if (scheduled) {
                        enqueued++
                    } else {
                        cancelledWork++
                    }
                }
                expired -> {
                    repository.updateLocalState(
                        key.serverKey,
                        key.accountId,
                        metadata.itemId,
                        DownloadLocalState.EXPIRED,
                        error = ERROR_EXPIRED
                    )
                    queue.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
                    cancelledWork++
                }
                else -> {
                    reconcileServerPending(key, metadata, row)
                    queue.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
                    cancelledWork++
                }
            }
        }
        for (row in existingRows) {
            if (row.itemId in serverItemIds) continue
            if (row.downloadId.isNotBlank()) {
                queue.cancel(key.serverKey, key.accountId, row.itemId, row.downloadId)
            }
            cancelledWork++
            if (row.localState == DownloadLocalState.DELETING || row.deletionRequestedAt != null) {
                continue
            }
            val outcome = repository.deleteDownload(
                key.serverKey,
                key.accountId,
                row.itemId,
                cleaner = null
            )
            if (outcome.deleted) removedStale++
        }
        queue.pruneFinishedWork()
        return OfflineSyncResult(
            upserted = upserted,
            enqueued = enqueued,
            cancelledWork = cancelledWork,
            removedStale = removedStale
        )
    }

    private suspend fun reconcileReadyDownload(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        request: DownloadWorkRequest
    ): Boolean {
        val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, metadata.itemId)
        if (copy != null && copy.downloadId == metadata.downloadId) {
            val row = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
            if (row != null && row.localState != DownloadLocalState.READY) {
                repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.READY,
                    error = ""
                )
            }
            queue.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
            return false
        }
        val row = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        if (row != null && row.localState != DownloadLocalState.QUEUED) {
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                DownloadLocalState.QUEUED,
                error = ""
            )
        }
        coordinator.enqueue(request)
        return true
    }

    private suspend fun reconcileServerPending(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        row: OfflineDownloadEntity
    ) {
        val serverFailed = metadata.serverStatus == DownloadServerStatus.FAILED ||
            metadata.serverStatus == DownloadServerStatus.CANCELLED
        if (serverFailed) return
        if (row.localState == DownloadLocalState.READY) return
        if (row.localState != DownloadLocalState.QUEUED) {
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                DownloadLocalState.QUEUED,
                error = ""
            )
        }
    }

    private companion object {
        const val ERROR_EXPIRED = "expired"
    }
}

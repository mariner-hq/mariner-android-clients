package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineDownloadErrorCodes
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository

/**
 * Reconciles a fetched server download list with local rows, files and work.
 *
 * M4 single-copy-per-item invariant: the server list may contain several
 * renditions for one item. A committed READY local copy is never replaced,
 * deleted or auto-enqueued over by a different server downloadId, and a
 * locally cancelled transfer is never auto-enqueued again until the user
 * explicitly retries or starts a download.
 */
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
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return emptyResult()
        }
        val existingRows = repository.listDownloads(key.serverKey, key.accountId)
        val existingByItem = existingRows.associateBy { it.itemId }
        val metadataByItem = metadataList.groupBy { it.itemId }
        val now = clock()
        var upserted = 0
        var enqueued = 0
        var cancelledWork = 0
        var removedStale = 0
        for ((itemId, candidates) in metadataByItem) {
            val existing = existingByItem[itemId]
            if (existing?.isOriginal == true) continue
            val metadata = selectMetadata(candidates, existing)
            val existingCommittedReady = existing != null &&
                existing.localState == DownloadLocalState.READY &&
                existing.relativePath.isNotBlank()
            val wasLocallyCancelled = existing != null &&
                existing.localState == DownloadLocalState.FAILED &&
                existing.error == OfflineDownloadErrorCodes.CANCELLED
            val row = repository.upsertServerDownload(metadata)
            if (row == null) {
                if (repository.isPurgePending(key.serverKey, key.accountId)) {
                    return OfflineSyncResult(upserted, enqueued, cancelledWork, removedStale)
                }
                continue
            }
            if (row.isOriginal) continue
            upserted++
            val cancelledIds = mutableSetOf<String>()
            fun cancelWork(downloadId: String) {
                if (downloadId.isBlank() || !cancelledIds.add(downloadId)) return
                queue.cancel(key.serverKey, key.accountId, itemId, downloadId)
                cancelledWork++
            }
            if (
                existing != null &&
                existing.downloadId.isNotBlank() &&
                existing.downloadId != metadata.downloadId
            ) {
                cancelWork(existing.downloadId)
            }
            for (other in candidates) {
                if (
                    other.downloadId != metadata.downloadId &&
                    other.downloadId != existing?.downloadId
                ) {
                    cancelWork(other.downloadId)
                }
            }
            val request = DownloadWorkRequest(
                serverKey = key.serverKey,
                accountId = key.accountId,
                itemId = itemId,
                downloadId = metadata.downloadId,
                container = metadata.container
            )
            val expired = metadata.expiresAt?.let { it <= now } == true
            when {
                row.localState == DownloadLocalState.DELETING ||
                    row.deletionRequestedAt != null -> {
                    cancelWork(metadata.downloadId)
                }
                expired -> {
                    val updated = repository.updateLocalState(
                        key.serverKey,
                        key.accountId,
                        itemId,
                        DownloadLocalState.EXPIRED,
                        error = ERROR_EXPIRED,
                        expectedDownloadId = row.downloadId
                    )
                    if (updated == null &&
                        repository.isPurgePending(key.serverKey, key.accountId)
                    ) {
                        return OfflineSyncResult(upserted, enqueued, cancelledWork, removedStale)
                    }
                    cancelWork(metadata.downloadId)
                }
                existingCommittedReady &&
                    row.localState == DownloadLocalState.READY &&
                    row.relativePath.isNotBlank() &&
                    metadata.downloadId != row.downloadId -> {
                    cancelWork(metadata.downloadId)
                }
                wasLocallyCancelled -> {
                    val restored = if (
                        row.localState != DownloadLocalState.FAILED ||
                        row.error != OfflineDownloadErrorCodes.CANCELLED
                    ) {
                        repository.updateLocalState(
                            key.serverKey,
                            key.accountId,
                            itemId,
                            DownloadLocalState.FAILED,
                            error = OfflineDownloadErrorCodes.CANCELLED,
                            expectedDownloadId = row.downloadId
                        )
                    } else {
                        row
                    }
                    if (restored == null &&
                        repository.isPurgePending(key.serverKey, key.accountId)
                    ) {
                        return OfflineSyncResult(upserted, enqueued, cancelledWork, removedStale)
                    }
                    cancelWork(metadata.downloadId)
                }
                metadata.serverStatus == DownloadServerStatus.READY -> {
                    val scheduled = reconcileReadyDownload(key, metadata, row, request)
                    if (scheduled) {
                        enqueued++
                    } else {
                        cancelWork(metadata.downloadId)
                    }
                }
                else -> {
                    reconcileServerPending(key, metadata, row)
                    cancelWork(metadata.downloadId)
                }
            }
        }
        for (row in existingRows) {
            if (row.isOriginal || row.itemId in metadataByItem.keys) continue
            if (repository.isPurgePending(key.serverKey, key.accountId)) {
                return OfflineSyncResult(upserted, enqueued, cancelledWork, removedStale)
            }
            if (row.downloadId.isNotBlank()) {
                queue.cancel(key.serverKey, key.accountId, row.itemId, row.downloadId)
            }
            cancelledWork++
            if (row.localState == DownloadLocalState.DELETING || row.deletionRequestedAt != null) {
                continue
            }
            val outcome = repository.deleteMatchingDownload(
                key.serverKey,
                key.accountId,
                row.itemId,
                downloadId = row.downloadId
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

    private fun selectMetadata(
        candidates: List<OfflineDownloadMetadata>,
        existing: OfflineDownloadEntity?
    ): OfflineDownloadMetadata {
        val existingDownloadId = existing?.downloadId?.takeIf { it.isNotBlank() }
        val matching = existingDownloadId?.let { id ->
            candidates.firstOrNull { it.downloadId == id }
        }
        if (matching != null) {
            val failed = matching.serverStatus == DownloadServerStatus.FAILED ||
                matching.serverStatus == DownloadServerStatus.CANCELLED
            if (!failed) return matching
            return candidates.firstOrNull { it.serverStatus == DownloadServerStatus.READY }
                ?: candidates.firstOrNull { !it.isFailedStatus() }
                ?: matching
        }
        return candidates.firstOrNull { it.serverStatus == DownloadServerStatus.READY }
            ?: candidates.firstOrNull { !it.isFailedStatus() }
            ?: candidates.first()
    }

    private fun OfflineDownloadMetadata.isFailedStatus(): Boolean =
        serverStatus == DownloadServerStatus.FAILED ||
            serverStatus == DownloadServerStatus.CANCELLED

    private suspend fun reconcileReadyDownload(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        row: OfflineDownloadEntity,
        request: DownloadWorkRequest
    ): Boolean {
        val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, metadata.itemId)
        if (copy != null) {
            if (copy.downloadId == metadata.downloadId &&
                row.localState != DownloadLocalState.READY
            ) {
                repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.READY,
                    error = "",
                    expectedDownloadId = row.downloadId
                )
            }
            return false
        }
        if (row.localState != DownloadLocalState.QUEUED) {
            val updated = repository.updateLocalState(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                DownloadLocalState.QUEUED,
                error = "",
                expectedDownloadId = row.downloadId
            )
            if (updated == null && repository.isPurgePending(key.serverKey, key.accountId)) {
                return false
            }
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) return false
        coordinator.enqueue(request)
        return true
    }

    private suspend fun reconcileServerPending(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        row: OfflineDownloadEntity
    ) {
        if (metadata.isFailedStatus()) return
        if (row.localState == DownloadLocalState.READY) return
        if (row.localState != DownloadLocalState.QUEUED) {
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                DownloadLocalState.QUEUED,
                error = "",
                expectedDownloadId = row.downloadId
            )
        }
    }

    private fun emptyResult(): OfflineSyncResult = OfflineSyncResult(
        upserted = 0,
        enqueued = 0,
        cancelledWork = 0,
        removedStale = 0
    )

    private companion object {
        const val ERROR_EXPIRED = "expired"
    }
}

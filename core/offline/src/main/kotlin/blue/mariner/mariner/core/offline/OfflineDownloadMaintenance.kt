package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException

/**
 * Internal purge, retry and restore reconciliation helpers. Callers serialize
 * these operations with the repository mutation mutex.
 */
internal class OfflineDownloadMaintenance(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()

    suspend fun executePurgeLocked(
        marker: OfflinePurgeEntity,
        cleaner: OfflineRemoteDownloadCleaner?,
        now: Long
    ): OfflinePurgeOutcome {
        val rows = downloads.listAll(marker.serverKey, marker.accountId)
        var remotePending = marker.remoteCleanupPending
        var errorCode = ""
        if (remotePending && cleaner != null) {
            val remoteOk = if (rows.isEmpty()) {
                true
            } else {
                runRemoteCleaner(cleaner, marker.serverKey, marker.accountId, rows)
            }
            if (remoteOk) {
                remotePending = false
            } else {
                errorCode = OfflineDownloadErrorCodes.REMOTE_CLEANUP_FAILED
            }
        }
        if (rows.isEmpty()) remotePending = false
        var localPending = false
        val remaining = mutableListOf<OfflineDownloadEntity>()
        for (row in rows) {
            val localOk = deleteLocalVerified(
                marker.serverKey,
                marker.accountId,
                row.relativePath
            )
            if (!localOk) {
                localPending = true
                remaining.add(row)
            } else if (remotePending) {
                remaining.add(
                    row.copy(relativePath = "", finalSizeBytes = 0, sizeBytes = 0)
                )
            }
        }
        fileStore.cleanupStaging(marker.serverKey, marker.accountId, maxAgeMillis = null)
        if (localPending) errorCode = OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
        if (!localPending && !remotePending) {
            database.withTransaction {
                downloads.clear(marker.serverKey, marker.accountId)
                purgeRequests.delete(marker)
            }
            return OfflinePurgeOutcome(complete = true)
        }
        database.withTransaction {
            val keepIds = remaining.map { it.itemId }.toSet()
            for (row in rows) {
                if (row.itemId !in keepIds) downloads.delete(row)
            }
            for (row in remaining) downloads.upsert(row)
            purgeRequests.upsert(
                marker.copy(
                    localCleanupPending = localPending,
                    remoteCleanupPending = remotePending,
                    attempts = marker.attempts + 1,
                    lastError = errorCode
                )
            )
        }
        return OfflinePurgeOutcome(
            complete = false,
            localCleanupPending = localPending,
            remoteCleanupPending = remotePending
        )
    }

    suspend fun retryItemsLocked(
        serverKey: String,
        accountId: String,
        rows: List<OfflineDownloadEntity>,
        cleaner: OfflineRemoteDownloadCleaner?,
        now: Long
    ) {
        val deletingRows = rows.map { row ->
            if (
                row.localState == DownloadLocalState.DELETING &&
                row.deletionRequestedAt != null
            ) {
                row
            } else {
                row.copy(
                    localState = DownloadLocalState.DELETING,
                    state = DownloadLocalState.DELETING.wire,
                    deletionRequestedAt = row.deletionRequestedAt ?: now,
                    updatedAt = now
                )
            }
        }
        val remoteOk = runRemoteCleaner(cleaner, serverKey, accountId, deletingRows)
        for (row in deletingRows) {
            downloads.upsert(row)
            val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
            if (remoteOk && localOk) {
                downloads.delete(row)
            } else if (localOk) {
                downloads.upsert(
                    row.copy(relativePath = "", finalSizeBytes = 0, sizeBytes = 0)
                )
            }
        }
    }

    suspend fun reconcileLocked(
        serverKey: String,
        accountId: String,
        now: Long
    ): OfflineRestoreResult {
        val rows = downloads.listAll(serverKey, accountId)
        val ready = mutableListOf<OfflineDownloadEntity>()
        val removed = mutableListOf<String>()
        val pendingDeletion = mutableListOf<String>()
        for (row in rows) {
            when {
                row.localState == DownloadLocalState.DELETING ||
                    row.deletionRequestedAt != null -> {
                    val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
                    if (localOk) {
                        downloads.delete(row)
                        removed.add(row.itemId)
                    } else {
                        pendingDeletion.add(row.itemId)
                        downloads.upsert(
                            row.copy(
                                localState = DownloadLocalState.DELETING,
                                state = DownloadLocalState.DELETING.wire,
                                deletionRequestedAt = row.deletionRequestedAt ?: now,
                                updatedAt = now
                            )
                        )
                    }
                }
                row.localState == DownloadLocalState.READY -> reconcileReadyLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    ready,
                    removed
                )
                row.localState == DownloadLocalState.EXPIRED -> {
                    deleteLocalVerified(serverKey, accountId, row.relativePath)
                    downloads.delete(row)
                    removed.add(row.itemId)
                }
                row.localState == DownloadLocalState.FAILED -> {
                    if (row.relativePath.isNotBlank()) {
                        deleteLocalVerified(serverKey, accountId, row.relativePath)
                        downloads.upsert(
                            row.copy(
                                relativePath = "",
                                finalSizeBytes = 0,
                                sizeBytes = 0,
                                updatedAt = now
                            )
                        )
                    }
                }
                row.localState == DownloadLocalState.DOWNLOADING -> {
                    if (row.relativePath.isNotBlank()) {
                        deleteLocalVerified(serverKey, accountId, row.relativePath)
                    }
                    downloads.upsert(
                        row.copy(
                            localState = DownloadLocalState.FAILED,
                            state = DownloadLocalState.FAILED.wire,
                            relativePath = "",
                            finalSizeBytes = 0,
                            sizeBytes = 0,
                            error = OfflineDownloadErrorCodes.INTERRUPTED,
                            updatedAt = now
                        )
                    )
                    removed.add(row.itemId)
                }
                row.localState == DownloadLocalState.QUEUED -> {
                    if (row.relativePath.isNotBlank()) {
                        deleteLocalVerified(serverKey, accountId, row.relativePath)
                        downloads.upsert(
                            row.copy(
                                relativePath = "",
                                finalSizeBytes = 0,
                                sizeBytes = 0,
                                updatedAt = now
                            )
                        )
                    }
                }
            }
        }
        return OfflineRestoreResult(
            ready = ready,
            removedItemIds = removed,
            pendingDeletionItemIds = pendingDeletion,
            pendingPurge = false
        )
    }

    private suspend fun reconcileReadyLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        ready: MutableList<OfflineDownloadEntity>,
        removed: MutableList<String>
    ) {
        val expired = row.expiresAt?.let { it <= now } == true
        val file = if (row.relativePath.isNotBlank()) {
            fileStore.resolveCommittedFile(serverKey, accountId, row.relativePath)
        } else {
            null
        }
        val validSize = file != null &&
            (row.finalSizeBytes <= 0 || file.length() == row.finalSizeBytes)
        if (expired || file == null || !validSize) {
            if (file != null) deleteLocalVerified(serverKey, accountId, row.relativePath)
            downloads.delete(row)
            removed.add(row.itemId)
            return
        }
        if (
            row.serverStatus == DownloadServerStatus.FAILED ||
            row.serverStatus == DownloadServerStatus.CANCELLED
        ) {
            deleteLocalVerified(serverKey, accountId, row.relativePath)
            downloads.upsert(
                row.copy(
                    localState = DownloadLocalState.FAILED,
                    state = DownloadLocalState.FAILED.wire,
                    relativePath = "",
                    finalSizeBytes = 0,
                    sizeBytes = 0,
                    error = OfflineDownloadErrorCodes.SERVER_FAILED,
                    updatedAt = now
                )
            )
            removed.add(row.itemId)
            return
        }
        ready.add(row)
    }

    suspend fun deleteLocalVerified(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): Boolean = fileStore.deleteCommitted(serverKey, accountId, relativePath)

    suspend fun runRemoteCleaner(
        cleaner: OfflineRemoteDownloadCleaner?,
        serverKey: String,
        accountId: String,
        rows: List<OfflineDownloadEntity>
    ): Boolean {
        if (cleaner == null) return true
        return try {
            cleaner.cleanup(serverKey, accountId, rows)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }
}

package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException

/**
 * Internal purge, retry and restore reconciliation helpers. Account purge and
 * restore are local-only per ADR-010; the remote cleaner is used only by
 * explicit item deletion retries.
 */
internal class OfflineDownloadMaintenance(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val playbackStates = database.playbackState()

    suspend fun executePurgeLocked(marker: OfflinePurgeEntity, now: Long): OfflinePurgeOutcome {
        val rows = downloads.listAll(marker.serverKey, marker.accountId)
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
            }
        }
        fileStore.cleanupStaging(marker.serverKey, marker.accountId, maxAgeMillis = null)
        playbackStates.clear(marker.serverKey, marker.accountId)
        if (!localPending) {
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
                    localCleanupPending = true,
                    remoteCleanupPending = false,
                    attempts = marker.attempts + 1,
                    lastError = OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
                )
            )
        }
        return OfflinePurgeOutcome(
            complete = false,
            localCleanupPending = true,
            remoteCleanupPending = false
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
        val remoteRows = deletingRows.filter { it.remoteCleanupPending }
        val remoteOk = when {
            remoteRows.isEmpty() -> true
            cleaner == null -> false
            else -> runRemoteCleaner(cleaner, serverKey, accountId, remoteRows)
        }
        for (row in deletingRows) {
            downloads.upsert(row)
            playbackStates.delete(serverKey, accountId, row.itemId)
            val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
            val remoteDone = remoteOk || !row.remoteCleanupPending
            if (localOk && remoteDone) {
                downloads.delete(row)
            } else {
                val errorCode = when {
                    !localOk -> OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
                    !remoteDone -> OfflineDownloadErrorCodes.REMOTE_CLEANUP_FAILED
                    else -> row.error
                }
                downloads.upsert(
                    row.copy(
                        relativePath = if (localOk) "" else row.relativePath,
                        finalSizeBytes = if (localOk) 0 else row.finalSizeBytes,
                        sizeBytes = if (localOk) 0 else row.sizeBytes,
                        deletionRequestedAt = row.deletionRequestedAt ?: now,
                        updatedAt = now,
                        remoteCleanupPending = !remoteDone,
                        error = errorCode
                    )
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
            when (row.localState) {
                DownloadLocalState.DELETING -> reconcileDeletingLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    removed,
                    pendingDeletion
                )
                DownloadLocalState.READY -> reconcileReadyLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    ready,
                    removed,
                    pendingDeletion
                )
                DownloadLocalState.EXPIRED -> {
                    playbackStates.delete(serverKey, accountId, row.itemId)
                    val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
                    if (localOk) {
                        downloads.delete(row)
                        removed.add(row.itemId)
                    } else {
                        retainPendingDeletionLocked(
                            row,
                            serverKey,
                            accountId,
                            now,
                            pendingDeletion
                        )
                    }
                }
                DownloadLocalState.FAILED -> reconcileFailedLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    pendingDeletion
                )
                DownloadLocalState.DOWNLOADING -> reconcileDownloadingLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    removed,
                    pendingDeletion
                )
                DownloadLocalState.QUEUED -> reconcileQueuedLocked(
                    row,
                    serverKey,
                    accountId,
                    now,
                    pendingDeletion
                )
            }
        }
        return OfflineRestoreResult(
            ready = ready,
            removedItemIds = removed,
            pendingDeletionItemIds = pendingDeletion,
            pendingPurge = false
        )
    }

    private suspend fun reconcileDeletingLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        removed: MutableList<String>,
        pendingDeletion: MutableList<String>
    ) {
        playbackStates.delete(serverKey, accountId, row.itemId)
        val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
        if (localOk && !row.remoteCleanupPending) {
            downloads.delete(row)
            removed.add(row.itemId)
            return
        }
        pendingDeletion.add(row.itemId)
        downloads.upsert(
            row.copy(
                localState = DownloadLocalState.DELETING,
                state = DownloadLocalState.DELETING.wire,
                deletionRequestedAt = row.deletionRequestedAt ?: now,
                updatedAt = now,
                relativePath = if (localOk) "" else row.relativePath,
                finalSizeBytes = if (localOk) 0 else row.finalSizeBytes,
                sizeBytes = if (localOk) 0 else row.sizeBytes
            )
        )
    }

    private suspend fun reconcileReadyLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        ready: MutableList<OfflineDownloadEntity>,
        removed: MutableList<String>,
        pendingDeletion: MutableList<String>
    ) {
        if (row.relativePath.isBlank()) {
            // Legacy v1 READY rows have no account-relative path; remove the
            // index row and never touch the legacy absolute filePath.
            downloads.delete(row)
            playbackStates.delete(serverKey, accountId, row.itemId)
            removed.add(row.itemId)
            return
        }
        val expired = row.expiresAt?.let { it <= now } == true
        val file = fileStore.resolveCommittedFile(serverKey, accountId, row.relativePath)
        val validSize = file != null &&
            (row.finalSizeBytes <= 0 || file.length() == row.finalSizeBytes)
        if (expired || file == null || !validSize) {
            val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
            if (localOk) {
                downloads.delete(row)
                playbackStates.delete(serverKey, accountId, row.itemId)
                removed.add(row.itemId)
            } else {
                retainPendingDeletionLocked(row, serverKey, accountId, now, pendingDeletion)
            }
            return
        }
        if (
            row.serverStatus == DownloadServerStatus.FAILED ||
            row.serverStatus == DownloadServerStatus.CANCELLED
        ) {
            val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
            if (!localOk) {
                retainPendingDeletionLocked(row, serverKey, accountId, now, pendingDeletion)
                return
            }
            playbackStates.delete(serverKey, accountId, row.itemId)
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

    private suspend fun reconcileFailedLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        pendingDeletion: MutableList<String>
    ) {
        playbackStates.delete(serverKey, accountId, row.itemId)
        if (row.relativePath.isBlank()) return
        val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
        if (localOk) {
            downloads.upsert(
                row.copy(
                    relativePath = "",
                    finalSizeBytes = 0,
                    sizeBytes = 0,
                    updatedAt = now
                )
            )
        } else {
            retainPendingDeletionLocked(row, serverKey, accountId, now, pendingDeletion)
        }
    }

    private suspend fun reconcileDownloadingLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        removed: MutableList<String>,
        pendingDeletion: MutableList<String>
    ) {
        playbackStates.delete(serverKey, accountId, row.itemId)
        val localOk = row.relativePath.isBlank() ||
            deleteLocalVerified(serverKey, accountId, row.relativePath)
        if (!localOk) {
            retainPendingDeletionLocked(row, serverKey, accountId, now, pendingDeletion)
            return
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

    private suspend fun reconcileQueuedLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        pendingDeletion: MutableList<String>
    ) {
        if (row.relativePath.isBlank()) {
            playbackStates.delete(serverKey, accountId, row.itemId)
            return
        }
        val localOk = deleteLocalVerified(serverKey, accountId, row.relativePath)
        if (localOk) {
            playbackStates.delete(serverKey, accountId, row.itemId)
            downloads.upsert(
                row.copy(
                    relativePath = "",
                    finalSizeBytes = 0,
                    sizeBytes = 0,
                    updatedAt = now
                )
            )
        } else {
            retainPendingDeletionLocked(row, serverKey, accountId, now, pendingDeletion)
        }
    }

    private suspend fun retainPendingDeletionLocked(
        row: OfflineDownloadEntity,
        serverKey: String,
        accountId: String,
        now: Long,
        pendingDeletion: MutableList<String>
    ) {
        pendingDeletion.add(row.itemId)
        playbackStates.delete(serverKey, accountId, row.itemId)
        downloads.upsert(
            row.copy(
                localState = DownloadLocalState.DELETING,
                state = DownloadLocalState.DELETING.wire,
                deletionRequestedAt = row.deletionRequestedAt ?: now,
                updatedAt = now,
                error = OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
            )
        )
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

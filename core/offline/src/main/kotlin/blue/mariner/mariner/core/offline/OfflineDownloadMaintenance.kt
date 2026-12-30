package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Internal purge, retry and restore reconciliation helpers. Account purge and
 * restore are local-only per ADR-010; the remote cleaner is used only by
 * explicit item deletion and its retries.
 */
internal class OfflineDownloadMaintenance(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val playbackStates = database.playbackState()

    // Persist intent and revoke playback together before any cancellable external work.
    suspend fun executePurgeLocked(marker: OfflinePurgeEntity, now: Long): OfflinePurgeOutcome {
        val serverKey = marker.serverKey
        val accountId = marker.accountId
        database.withTransaction {
            purgeRequests.upsert(marker)
            downloads.markAccountDeleting(serverKey, accountId, now)
            playbackStates.clear(serverKey, accountId)
        }
        val rows = downloads.listAll(serverKey, accountId)
        val deleted = rows.filter { deleteLocalVerified(it) }
        fileStore.cleanupStaging(serverKey, accountId, maxAgeMillis = null)
        val complete = deleted.size == rows.size
        database.withTransaction {
            if (complete) {
                downloads.clear(serverKey, accountId)
                purgeRequests.delete(marker)
            } else {
                for (row in deleted) downloads.delete(row)
                purgeRequests.upsert(
                    marker.copy(
                        localCleanupPending = true,
                        remoteCleanupPending = false,
                        attempts = marker.attempts + 1,
                        lastError = OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
                    )
                )
            }
        }
        return OfflinePurgeOutcome(complete = complete, localCleanupPending = !complete)
    }

    // Serialize explicit requests and retries, but let a cleaner's unauthorized
    // response re-enter local account purge without waiting for itself.
    private val deletion = Mutex()

    suspend fun deleteItem(
        serverKey: String,
        accountId: String,
        itemId: String,
        cleaner: OfflineRemoteDownloadCleaner?,
        expectedDownloadId: String?
    ): OfflineDeleteOutcome = deletion.withLock {
        val deleting = mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) {
                return OfflineDeleteOutcome(deleted = false, pending = true)
            }
            val row = downloads.find(serverKey, accountId, itemId)
                ?: return OfflineDeleteOutcome(deleted = true, pending = false)
            if (expectedDownloadId != null && row.downloadId != expectedDownloadId) {
                return OfflineDeleteOutcome(deleted = false, pending = false)
            }
            val marked = row.deleting(clock()).copy(
                remoteCleanupPending = !row.isOriginal &&
                    (cleaner != null || row.remoteCleanupPending)
            )
            database.withTransaction {
                downloads.upsert(marked)
                playbackStates.delete(serverKey, accountId, itemId)
            }
            marked
        }
        val deleted = cleanItems(listOf(deleting), cleaner)
        OfflineDeleteOutcome(deleted = deleted, pending = !deleted)
    }

    suspend fun retryPending(cleaner: OfflineRemoteDownloadCleaner?): OfflineRetrySummary =
        deletion.withLock {
            val groups = mutation.withLock {
                for (marker in purgeRequests.listAll()) executePurgeLocked(marker, clock())
                downloads.listPendingDeletions().groupBy { it.serverKey to it.accountId }
            }
            for (rows in groups.values) cleanItems(rows, cleaner)
            mutation.withLock {
                OfflineRetrySummary(
                    purgeRequests.listAll().size,
                    downloads.listPendingDeletions().size
                )
            }
        }

    private suspend fun currentMarker(row: OfflineDownloadEntity): OfflineDownloadEntity? {
        if (purgeRequests.find(row.serverKey, row.accountId) != null) return null
        val current = downloads.find(row.serverKey, row.accountId, row.itemId) ?: return null
        return current.takeIf {
            it.downloadId == row.downloadId &&
                it.deletionRequestedAt == row.deletionRequestedAt &&
                (it.localState == DownloadLocalState.DELETING || it.deletionRequestedAt != null)
        }
    }

    private suspend fun cleanItems(
        rows: List<OfflineDownloadEntity>,
        cleaner: OfflineRemoteDownloadCleaner?
    ): Boolean {
        val remote = mutation.withLock {
            rows.filter { !it.isOriginal && it.remoteCleanupPending && currentMarker(it) != null }
        }
        val remoteOk = remote.isNotEmpty() && cleaner != null && runRemoteCleaner(cleaner, remote)
        return mutation.withLock {
            var complete = true
            for (row in rows) {
                val current = currentMarker(row) ?: continue
                if (!finishDeletion(current, remoteOk, clock())) complete = false
            }
            complete
        }
    }

    private fun OfflineDownloadEntity.deleting(now: Long) = copy(
        localState = DownloadLocalState.DELETING,
        state = DownloadLocalState.DELETING.wire,
        deletionRequestedAt = deletionRequestedAt ?: now,
        updatedAt = now
    )

    private suspend fun finishDeletion(
        row: OfflineDownloadEntity,
        remoteOk: Boolean,
        now: Long
    ): Boolean {
        val localOk = deleteLocalVerified(row)
        val pending = !row.isOriginal && row.remoteCleanupPending && !remoteOk
        val deleted = localOk && !pending
        database.withTransaction {
            playbackStates.delete(row.serverKey, row.accountId, row.itemId)
            if (deleted) {
                downloads.delete(row)
            } else {
                downloads.upsert(
                    row.deleting(now).copy(
                        relativePath = if (localOk) "" else row.relativePath,
                        finalSizeBytes = if (localOk) 0 else row.finalSizeBytes,
                        sizeBytes = if (localOk) 0 else row.sizeBytes,
                        remoteCleanupPending = pending,
                        error = if (localOk) {
                            OfflineDownloadErrorCodes.REMOTE_CLEANUP_FAILED
                        } else {
                            OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
                        }
                    )
                )
            }
        }
        return deleted
    }

    suspend fun reconcileLocked(
        serverKey: String,
        accountId: String,
        now: Long,
        running: List<OfflineStagedDownload>
    ): OfflineRestoreResult {
        val rows = downloads.listAll(serverKey, accountId)
        val ready = mutableListOf<OfflineDownloadEntity>()
        val removed = mutableListOf<String>()
        val pendingDeletion = mutableListOf<String>()
        for (row in rows) {
            if (row.localState == DownloadLocalState.DELETING || row.deletionRequestedAt != null) {
                if (finishDeletion(row, remoteOk = false, now)) {
                    removed.add(row.itemId)
                } else {
                    pendingDeletion.add(row.itemId)
                }
                continue
            }
            val replacement = when (row.localState) {
                DownloadLocalState.READY -> {
                    if (!validCopy(row, now)) {
                        null
                    } else if (row.serverStatus == DownloadServerStatus.FAILED ||
                        row.serverStatus == DownloadServerStatus.CANCELLED
                    ) {
                        row.failed(OfflineDownloadErrorCodes.SERVER_FAILED)
                    } else {
                        ready.add(row)
                        continue
                    }
                }
                DownloadLocalState.DOWNLOADING, DownloadLocalState.QUEUED -> {
                    if (running.any {
                            it.itemId == row.itemId && it.downloadId == row.downloadId
                        }
                    ) {
                        continue
                    }
                    if (row.localState == DownloadLocalState.QUEUED) {
                        row
                    } else {
                        row.failed(OfflineDownloadErrorCodes.INTERRUPTED)
                    }
                }
                DownloadLocalState.FAILED -> row
                DownloadLocalState.EXPIRED, DownloadLocalState.DELETING -> null
            }
            val deleted = deleteLocalVerified(row)
            database.withTransaction {
                playbackStates.delete(serverKey, accountId, row.itemId)
                when {
                    !deleted -> downloads.upsert(
                        row.deleting(
                            now
                        ).copy(error = OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED)
                    )
                    replacement == null -> downloads.delete(row)
                    replacement != row || row.relativePath.isNotBlank() -> downloads.upsert(
                        replacement.copy(
                            relativePath = "",
                            finalSizeBytes = 0,
                            sizeBytes = 0,
                            updatedAt = now
                        )
                    )
                    else -> Unit
                }
            }
            if (!deleted) {
                pendingDeletion.add(row.itemId)
            } else if (replacement != row) {
                removed.add(row.itemId)
            }
        }
        return OfflineRestoreResult(
            ready = ready,
            removedItemIds = removed,
            pendingDeletionItemIds = pendingDeletion,
            pendingPurge = false
        )
    }

    private suspend fun validCopy(row: OfflineDownloadEntity, now: Long): Boolean {
        // Legacy absolute filePath is never a trusted local copy.
        if (row.relativePath.isBlank() || row.expiresAt?.let { it <= now } == true) return false
        val file = fileStore.resolveCommittedFile(row.serverKey, row.accountId, row.relativePath)
            ?: return false
        return row.finalSizeBytes <= 0 || file.length() == row.finalSizeBytes
    }

    private fun OfflineDownloadEntity.failed(code: String) = copy(
        localState = DownloadLocalState.FAILED,
        state = DownloadLocalState.FAILED.wire,
        error = code
    )

    private suspend fun deleteLocalVerified(row: OfflineDownloadEntity): Boolean =
        fileStore.deleteCommitted(row.serverKey, row.accountId, row.relativePath)

    private suspend fun runRemoteCleaner(
        cleaner: OfflineRemoteDownloadCleaner,
        rows: List<OfflineDownloadEntity>
    ): Boolean = try {
        val owner = rows.first()
        cleaner.cleanup(owner.serverKey, owner.accountId, rows)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        false
    }
}

package blue.mariner.mariner.core.offline

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Account-scoped download repository. Server and account keys fence every
 * query, mutation and file operation; local media bytes live only under the
 * account root owned by [OfflineFileStore].
 */
class OfflineDownloadRepository(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val stagingMaxAgeMillis: Long = DEFAULT_STAGING_MAX_AGE_MILLIS
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val mutation = Mutex()
    private val maintenance = OfflineDownloadMaintenance(database, fileStore, clock)
    private val reader = OfflineDownloadReader(database, fileStore, mutation, ioDispatcher)

    fun observeDownloads(serverKey: String, accountId: String): Flow<List<OfflineDownloadEntity>> =
        downloads.observeAll(serverKey, accountId).flowOn(ioDispatcher)

    suspend fun listDownloads(serverKey: String, accountId: String): List<OfflineDownloadEntity> =
        withContext(ioDispatcher) {
            downloads.listAll(serverKey, accountId)
        }

    suspend fun findItem(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        downloads.find(serverKey, accountId, itemId)
    }

    suspend fun findByDownloadId(
        serverKey: String,
        accountId: String,
        downloadId: String
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        downloads.findByDownloadId(serverKey, accountId, downloadId)
    }

    suspend fun lookupLocalCopy(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflineLocalCopy? = reader.lookupLocalCopy(serverKey, accountId, itemId)

    suspend fun lookupLocalCopyByDownloadId(
        serverKey: String,
        accountId: String,
        downloadId: String
    ): OfflineLocalCopy? = reader.lookupLocalCopyByDownloadId(serverKey, accountId, downloadId)

    suspend fun readLocalBytes(serverKey: String, accountId: String, itemId: String): ByteArray? =
        reader.readLocalBytes(serverKey, accountId, itemId)

    suspend fun upsertServerDownload(metadata: OfflineDownloadMetadata): OfflineDownloadEntity =
        withContext(ioDispatcher) {
            mutation.withLock {
                val now = clock()
                val existing = downloads.find(
                    metadata.serverKey,
                    metadata.accountId,
                    metadata.itemId
                )
                val entity = if (existing == null) {
                    OfflineDownloadMapping.newFromServer(metadata, now)
                } else if (existing.downloadId == metadata.downloadId) {
                    val serverFailed =
                        metadata.serverStatus == DownloadServerStatus.FAILED ||
                            metadata.serverStatus == DownloadServerStatus.CANCELLED
                    if (serverFailed && existing.relativePath.isNotBlank()) {
                        fileStore.deleteCommitted(
                            existing.serverKey,
                            existing.accountId,
                            existing.relativePath
                        )
                    }
                    OfflineDownloadMapping.updatedFromServer(existing, metadata, now)
                } else {
                    if (existing.relativePath.isNotBlank()) {
                        fileStore.deleteCommitted(
                            existing.serverKey,
                            existing.accountId,
                            existing.relativePath
                        )
                    }
                    OfflineDownloadMapping.newFromServer(metadata, now)
                        .copy(createdAt = existing.createdAt)
                }
                downloads.upsert(entity)
                entity
            }
        }

    suspend fun updateProgress(
        serverKey: String,
        accountId: String,
        itemId: String,
        progress: DownloadProgress
    ): Boolean = withContext(ioDispatcher) {
        downloads.updateProgress(
            serverKey = serverKey,
            accountId = accountId,
            itemId = itemId,
            done = progress.done,
            total = progress.total,
            percent = progress.percent,
            rate = progress.rate,
            unit = progress.unit,
            updatedAt = clock()
        ) > 0
    }

    suspend fun updateServerState(
        serverKey: String,
        accountId: String,
        itemId: String,
        serverStatus: DownloadServerStatus,
        error: String? = null,
        expiresAt: Long? = null,
        readyAt: Long? = null,
        waitingReason: String? = null,
        progress: DownloadProgress? = null
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            val updated = row.copy(
                serverStatus = serverStatus,
                error = error.orEmpty(),
                expiresAt = expiresAt,
                readyAt = readyAt,
                waitingReason = waitingReason.orEmpty(),
                progressDone = progress?.done ?: row.progressDone,
                progressTotal = if (progress != null) progress.total else row.progressTotal,
                progressPercent = if (progress != null) progress.percent else row.progressPercent,
                progressRate = if (progress != null) progress.rate else row.progressRate,
                progressUnit = progress?.unit ?: row.progressUnit,
                updatedAt = clock()
            )
            downloads.upsert(updated)
            updated
        }
    }

    suspend fun updateLocalState(
        serverKey: String,
        accountId: String,
        itemId: String,
        localState: DownloadLocalState,
        error: String? = null,
        expiresAt: Long? = null
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.localState == DownloadLocalState.DELETING &&
                localState != DownloadLocalState.DELETING
            ) {
                return@withLock row
            }
            val now = clock()
            val updated = row.copy(
                localState = localState,
                state = localState.wire,
                error = error.orEmpty(),
                expiresAt = expiresAt ?: row.expiresAt,
                deletionRequestedAt = if (localState == DownloadLocalState.DELETING) {
                    row.deletionRequestedAt ?: now
                } else {
                    null
                },
                updatedAt = now
            )
            downloads.upsert(updated)
            updated
        }
    }

    suspend fun beginDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        container: String
    ): OfflineStagedDownload? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.downloadId != downloadId) return@withLock null
            if (row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null
            ) {
                return@withLock null
            }
            val effectiveContainer = container.ifBlank { row.container }
            val staged = fileStore.createStaging(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = effectiveContainer
            )
            val updated = row.copy(
                localState = DownloadLocalState.DOWNLOADING,
                state = DownloadLocalState.DOWNLOADING.wire,
                error = "",
                deletionRequestedAt = null,
                updatedAt = clock()
            )
            downloads.upsert(updated)
            OfflineStagedDownload(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = effectiveContainer,
                stagedFile = staged,
                row = updated
            )
        }
    }

    suspend fun commitStagedDownload(staged: OfflineStagedDownload): CommittedDownloadFile? =
        withContext(ioDispatcher) {
            mutation.withLock {
                if (!downloadStillEligible(staged)) {
                    fileStore.abortStaging(staged.stagedFile)
                    return@withLock null
                }
                try {
                    fileStore.commitStaging(staged.stagedFile)
                } catch (error: Exception) {
                    fileStore.abortStaging(staged.stagedFile)
                    throw error
                }
            }
        }

    suspend fun publishCommittedDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        relativePath: String,
        finalSizeBytes: Long
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) {
                fileStore.deleteCommitted(serverKey, accountId, relativePath)
                return@withLock null
            }
            val row = downloads.find(serverKey, accountId, itemId)
            if (
                row == null ||
                row.downloadId != downloadId ||
                row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null
            ) {
                fileStore.deleteCommitted(serverKey, accountId, relativePath)
                return@withLock null
            }
            val file = fileStore.resolveCommittedFile(serverKey, accountId, relativePath)
            if (file == null || file.length() != finalSizeBytes) {
                fileStore.deleteCommitted(serverKey, accountId, relativePath)
                return@withLock null
            }
            if (row.finalSizeBytes > 0 && row.finalSizeBytes != finalSizeBytes) {
                fileStore.deleteCommitted(serverKey, accountId, relativePath)
                return@withLock null
            }
            val now = clock()
            val updated = row.copy(
                localState = DownloadLocalState.READY,
                state = DownloadLocalState.READY.wire,
                serverStatus = DownloadServerStatus.READY,
                relativePath = relativePath,
                finalSizeBytes = finalSizeBytes,
                sizeBytes = finalSizeBytes,
                filePath = "",
                error = "",
                progressDone = finalSizeBytes,
                progressTotal = finalSizeBytes,
                progressPercent = 100.0,
                progressRate = null,
                progressUnit = "bytes",
                readyAt = row.readyAt ?: now,
                deletionRequestedAt = null,
                updatedAt = now
            )
            downloads.upsert(updated)
            updated
        }
    }

    suspend fun discardCommittedDownload(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): Boolean = fileStore.deleteCommitted(serverKey, accountId, relativePath)

    suspend fun abortStagedDownload(staged: OfflineStagedDownload) {
        fileStore.abortStaging(staged.stagedFile)
    }

    suspend fun markDownloadFailed(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        errorCode: String
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.downloadId != downloadId) return@withLock null
            if (row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null
            ) {
                return@withLock null
            }
            if (row.relativePath.isNotBlank()) {
                fileStore.deleteCommitted(serverKey, accountId, row.relativePath)
            }
            val updated = row.copy(
                localState = DownloadLocalState.FAILED,
                state = DownloadLocalState.FAILED.wire,
                relativePath = "",
                finalSizeBytes = 0,
                sizeBytes = 0,
                filePath = "",
                error = errorCode,
                updatedAt = clock(),
                deletionRequestedAt = null
            )
            downloads.upsert(updated)
            updated
        }
    }

    suspend fun deleteDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineDeleteOutcome = withContext(ioDispatcher) {
        mutation.withLock {
            val row = downloads.find(serverKey, accountId, itemId)
                ?: return@withLock OfflineDeleteOutcome(deleted = true, pending = false)
            val now = clock()
            val deleting = row.copy(
                localState = DownloadLocalState.DELETING,
                state = DownloadLocalState.DELETING.wire,
                deletionRequestedAt = row.deletionRequestedAt ?: now,
                updatedAt = now
            )
            downloads.upsert(deleting)
            val remoteOk = maintenance.runRemoteCleaner(
                cleaner,
                serverKey,
                accountId,
                listOf(deleting)
            )
            val localOk = maintenance.deleteLocalVerified(
                serverKey,
                accountId,
                deleting.relativePath
            )
            if (remoteOk && localOk) {
                downloads.delete(deleting)
                OfflineDeleteOutcome(deleted = true, pending = false)
            } else {
                val retained = if (localOk) {
                    deleting.copy(relativePath = "", finalSizeBytes = 0, sizeBytes = 0)
                } else {
                    deleting
                }
                downloads.upsert(retained)
                OfflineDeleteOutcome(deleted = false, pending = true)
            }
        }
    }

    suspend fun purgeAccount(
        serverKey: String,
        accountId: String,
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflinePurgeOutcome = withContext(ioDispatcher) {
        mutation.withLock {
            val now = clock()
            val existing = purgeRequests.find(serverKey, accountId)
            val marker = OfflinePurgeEntity(
                serverKey = serverKey,
                accountId = accountId,
                requestedAt = existing?.requestedAt ?: now,
                localCleanupPending = true,
                remoteCleanupPending = existing?.remoteCleanupPending == true || cleaner != null,
                attempts = existing?.attempts ?: 0,
                lastError = existing?.lastError.orEmpty()
            )
            purgeRequests.upsert(marker)
            downloads.markAccountDeleting(serverKey, accountId, now)
            maintenance.executePurgeLocked(marker, cleaner, now)
        }
    }

    suspend fun retryPendingDeletions(
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineRetrySummary = withContext(ioDispatcher) {
        mutation.withLock {
            val now = clock()
            for (marker in purgeRequests.listAll()) {
                downloads.markAccountDeleting(marker.serverKey, marker.accountId, now)
                maintenance.executePurgeLocked(marker, cleaner, now)
            }
            val markerKeys = purgeRequests.listAll()
                .map { it.serverKey to it.accountId }
                .toSet()
            val pendingGroups = downloads.listPendingDeletions()
                .filter { (it.serverKey to it.accountId) !in markerKeys }
                .groupBy { it.serverKey to it.accountId }
            for ((key, rows) in pendingGroups) {
                maintenance.retryItemsLocked(key.first, key.second, rows, cleaner, now)
            }
            OfflineRetrySummary(
                pendingPurges = purgeRequests.listAll().size,
                pendingItems = downloads.listPendingDeletions().size
            )
        }
    }

    suspend fun restoreLocalCatalogue(
        serverKey: String,
        accountId: String,
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineRestoreResult = withContext(ioDispatcher) {
        mutation.withLock {
            val now = clock()
            fileStore.cleanupStaging(serverKey, accountId, stagingMaxAgeMillis)
            val marker = purgeRequests.find(serverKey, accountId)
            if (marker != null) {
                downloads.markAccountDeleting(serverKey, accountId, now)
                val outcome = maintenance.executePurgeLocked(marker, cleaner, now)
                val remaining = downloads.listAll(serverKey, accountId)
                return@withLock OfflineRestoreResult(
                    ready = emptyList(),
                    removedItemIds = emptyList(),
                    pendingDeletionItemIds = remaining.map { it.itemId },
                    pendingPurge = !outcome.complete
                )
            }
            maintenance.reconcileLocked(serverKey, accountId, now)
        }
    }

    private suspend fun downloadStillEligible(staged: OfflineStagedDownload): Boolean {
        if (purgeRequests.find(staged.serverKey, staged.accountId) != null) return false
        val row = downloads.find(staged.serverKey, staged.accountId, staged.itemId)
            ?: return false
        return row.downloadId == staged.downloadId &&
            row.localState != DownloadLocalState.DELETING &&
            row.deletionRequestedAt == null
    }

    companion object {
        const val DEFAULT_STAGING_MAX_AGE_MILLIS: Long = 24L * 60L * 60L * 1000L
    }
}

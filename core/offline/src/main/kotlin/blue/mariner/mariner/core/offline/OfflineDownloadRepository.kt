package blue.mariner.mariner.core.offline

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
    private val playbackStates = database.playbackState()
    private val mutation = Mutex()
    private val maintenance = OfflineDownloadMaintenance(database, fileStore, clock)
    private val reader = OfflineDownloadReader(database, fileStore, mutation, ioDispatcher)
    private val sync = OfflineDownloadSync(database, fileStore, mutation, ioDispatcher, clock)
    private val playbackStore = OfflinePlaybackStateStore(
        database,
        fileStore,
        mutation,
        ioDispatcher,
        clock
    )

    fun observeDownloads(serverKey: String, accountId: String): Flow<List<OfflineDownloadEntity>> =
        downloads.observeAll(serverKey, accountId).flowOn(ioDispatcher)

    fun observePurgePending(serverKey: String, accountId: String): Flow<Boolean> =
        purgeRequests.observe(serverKey, accountId).map { it != null }.flowOn(ioDispatcher)

    suspend fun isPurgePending(serverKey: String, accountId: String): Boolean =
        withContext(ioDispatcher) {
            purgeRequests.find(serverKey, accountId) != null
        }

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

    suspend fun saveLocalPlaybackState(
        serverKey: String,
        accountId: String,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double? = null,
        completed: Boolean = false
    ): OfflinePlaybackStateEntity? = playbackStore.save(
        serverKey,
        accountId,
        itemId,
        positionSeconds,
        durationSeconds,
        completed
    )

    suspend fun readLocalPlaybackState(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflinePlaybackStateEntity? = playbackStore.read(serverKey, accountId, itemId)

    suspend fun readLocalResume(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflinePlaybackStateEntity? = readLocalPlaybackState(serverKey, accountId, itemId)

    suspend fun clearLocalPlaybackState(
        serverKey: String,
        accountId: String,
        itemId: String
    ): Boolean = playbackStore.clear(serverKey, accountId, itemId)

    suspend fun clearAccountPlaybackState(serverKey: String, accountId: String): Int =
        playbackStore.clearAccount(serverKey, accountId)

    suspend fun upsertServerDownload(metadata: OfflineDownloadMetadata): OfflineDownloadEntity? =
        sync.upsertServerDownload(metadata)

    suspend fun updateProgress(
        serverKey: String,
        accountId: String,
        itemId: String,
        progress: DownloadProgress
    ): Boolean = sync.updateProgress(serverKey, accountId, itemId, progress)

    suspend fun updateServerState(
        serverKey: String,
        accountId: String,
        itemId: String,
        serverStatus: DownloadServerStatus,
        error: String? = null,
        expiresAt: Long? = null,
        readyAt: Long? = null,
        waitingReason: String? = null,
        progress: DownloadProgress? = null,
        hdr: Boolean? = null,
        deliveredMode: String? = null,
        subtitleTrackId: String? = null
    ): OfflineDownloadEntity? = sync.updateServerState(
        serverKey,
        accountId,
        itemId,
        serverStatus,
        error,
        expiresAt,
        readyAt,
        waitingReason,
        progress,
        hdr,
        deliveredMode,
        subtitleTrackId
    )

    suspend fun updateLocalState(
        serverKey: String,
        accountId: String,
        itemId: String,
        localState: DownloadLocalState,
        error: String? = null,
        expiresAt: Long? = null
    ): OfflineDownloadEntity? = sync.updateLocalState(
        serverKey,
        accountId,
        itemId,
        localState,
        error,
        expiresAt
    )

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
            playbackStates.delete(serverKey, accountId, itemId)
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
            if (purgeRequests.find(serverKey, accountId) != null) {
                return@withLock OfflineDeleteOutcome(deleted = false, pending = true)
            }
            val row = downloads.find(serverKey, accountId, itemId)
                ?: return@withLock OfflineDeleteOutcome(deleted = true, pending = false)
            val now = clock()
            playbackStates.delete(serverKey, accountId, itemId)
            val deleting = row.copy(
                localState = DownloadLocalState.DELETING,
                state = DownloadLocalState.DELETING.wire,
                deletionRequestedAt = row.deletionRequestedAt ?: now,
                updatedAt = now,
                remoteCleanupPending = false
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
                val retained = deleting.copy(
                    relativePath = if (localOk) "" else deleting.relativePath,
                    finalSizeBytes = if (localOk) 0 else deleting.finalSizeBytes,
                    sizeBytes = if (localOk) 0 else deleting.sizeBytes,
                    remoteCleanupPending = !remoteOk,
                    error = if (!localOk) {
                        OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED
                    } else {
                        OfflineDownloadErrorCodes.REMOTE_CLEANUP_FAILED
                    }
                )
                downloads.upsert(retained)
                OfflineDeleteOutcome(deleted = false, pending = true)
            }
        }
    }

    suspend fun purgeAccount(serverKey: String, accountId: String): OfflinePurgeOutcome =
        withContext(ioDispatcher) {
            mutation.withLock {
                val now = clock()
                val existing = purgeRequests.find(serverKey, accountId)
                val marker = OfflinePurgeEntity(
                    serverKey = serverKey,
                    accountId = accountId,
                    requestedAt = existing?.requestedAt ?: now,
                    localCleanupPending = true,
                    remoteCleanupPending = false,
                    attempts = existing?.attempts ?: 0,
                    lastError = existing?.lastError.orEmpty()
                )
                purgeRequests.upsert(marker)
                downloads.markAccountDeleting(serverKey, accountId, now)
                playbackStates.clear(serverKey, accountId)
                maintenance.executePurgeLocked(marker, now)
            }
        }

    suspend fun retryPendingDeletions(
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineRetrySummary = withContext(ioDispatcher) {
        mutation.withLock {
            val now = clock()
            for (marker in purgeRequests.listAll()) {
                downloads.markAccountDeleting(marker.serverKey, marker.accountId, now)
                maintenance.executePurgeLocked(marker, now)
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

    suspend fun restoreLocalCatalogue(serverKey: String, accountId: String): OfflineRestoreResult =
        withContext(ioDispatcher) {
            mutation.withLock {
                val now = clock()
                fileStore.cleanupStaging(serverKey, accountId, stagingMaxAgeMillis)
                val marker = purgeRequests.find(serverKey, accountId)
                if (marker != null) {
                    downloads.markAccountDeleting(serverKey, accountId, now)
                    val outcome = maintenance.executePurgeLocked(marker, now)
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

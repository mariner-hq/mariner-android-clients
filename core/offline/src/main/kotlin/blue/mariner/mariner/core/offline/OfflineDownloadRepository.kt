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
    private val mutation = Mutex()
    internal val transfers =
        OfflineDownloadTransfers(database, fileStore, mutation, ioDispatcher, clock)
    private val maintenance = OfflineDownloadMaintenance(database, fileStore, mutation, clock)
    private val reader = OfflineDownloadReader(database, fileStore, mutation, ioDispatcher)
    private val sync =
        OfflineDownloadSync(database, fileStore, mutation, ioDispatcher, clock, transfers)
    private val playbackStore = OfflinePlaybackStateStore(
        database,
        fileStore,
        mutation,
        ioDispatcher,
        clock
    )
    val playbackOutbox = OfflinePlaybackOutbox(playbackStore)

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
    )?.state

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

    /** Reserve the item for an original. Only schedule work when this returns a row. */
    suspend fun enqueueOriginal(metadata: OfflineDownloadMetadata): OfflineDownloadEntity? =
        sync.enqueueOriginal(metadata)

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
        expiresAt: Long? = null,
        expectedDownloadId: String? = null
    ): OfflineDownloadEntity? = sync.updateLocalState(
        serverKey,
        accountId,
        itemId,
        localState,
        error,
        expiresAt,
        expectedDownloadId = expectedDownloadId
    )

    internal suspend fun prepareRetry(request: DownloadWorkRequest) {
        sync.updateLocalState(
            request.serverKey,
            request.accountId,
            request.itemId,
            DownloadLocalState.QUEUED,
            error = "",
            expiresAt = null,
            retryDownloadId = request.downloadId
        )
    }

    suspend fun beginDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        container: String
    ): OfflineStagedDownload? = transfers.begin(serverKey, accountId, itemId, downloadId, container)

    suspend fun commitStagedDownload(staged: OfflineStagedDownload): CommittedDownloadFile? =
        transfers.commit(staged)

    suspend fun publishCommittedDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        relativePath: String,
        finalSizeBytes: Long
    ): OfflineDownloadEntity? = transfers.publish(
        serverKey,
        accountId,
        itemId,
        downloadId,
        relativePath,
        finalSizeBytes
    )

    suspend fun discardCommittedDownload(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): Boolean = fileStore.deleteCommitted(serverKey, accountId, relativePath)

    suspend fun abortStagedDownload(staged: OfflineStagedDownload) {
        transfers.finish(staged, errorCode = null)
    }

    suspend fun markDownloadFailed(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        errorCode: String
    ): OfflineDownloadEntity? = transfers.fail(serverKey, accountId, itemId, downloadId, errorCode)

    suspend fun deleteDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineDeleteOutcome = deleteMatchingDownload(serverKey, accountId, itemId, cleaner, null)

    suspend fun deleteMatchingDownload(
        serverKey: String,
        accountId: String,
        itemId: String,
        cleaner: OfflineRemoteDownloadCleaner? = null,
        downloadId: String?
    ): OfflineDeleteOutcome = withContext(ioDispatcher) {
        maintenance.deleteItem(serverKey, accountId, itemId, cleaner, downloadId)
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
                maintenance.executePurgeLocked(marker, now)
            }
        }

    suspend fun retryPendingDeletions(
        cleaner: OfflineRemoteDownloadCleaner? = null
    ): OfflineRetrySummary = withContext(ioDispatcher) {
        maintenance.retryPending(cleaner)
    }

    suspend fun restoreLocalCatalogue(serverKey: String, accountId: String): OfflineRestoreResult =
        withContext(ioDispatcher) {
            mutation.withLock {
                val now = clock()
                val marker = purgeRequests.find(serverKey, accountId)
                if (marker != null) {
                    val outcome = maintenance.executePurgeLocked(marker, now)
                    val remaining = downloads.listAll(serverKey, accountId)
                    return@withLock OfflineRestoreResult(
                        ready = emptyList(),
                        removedItemIds = emptyList(),
                        pendingDeletionItemIds = remaining.map { it.itemId },
                        pendingPurge = !outcome.complete
                    )
                }
                val running = transfers.runningLocked(serverKey, accountId)
                fileStore.cleanupStaging(
                    serverKey,
                    accountId,
                    stagingMaxAgeMillis,
                    running.map { it.stagedFile.stagingFile }.toSet()
                )
                maintenance.reconcileLocked(serverKey, accountId, now, running)
            }
        }

    companion object {
        const val DEFAULT_STAGING_MAX_AGE_MILLIS: Long = 24L * 60L * 60L * 1000L
    }
}

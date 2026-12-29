package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Server metadata sync guarded by account purge markers and local-copy retention. */
internal class OfflineDownloadSync(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long,
    private val transfers: OfflineDownloadTransfers
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val playbackStates = database.playbackState()

    suspend fun upsertServerDownload(metadata: OfflineDownloadMetadata): OfflineDownloadEntity? =
        withContext(ioDispatcher) {
            mutation.withLock {
                if (purgeRequests.find(metadata.serverKey, metadata.accountId) != null) {
                    return@withLock null
                }
                val now = clock()
                val existing = downloads.find(
                    metadata.serverKey,
                    metadata.accountId,
                    metadata.itemId
                )
                val entity = when {
                    existing == null -> OfflineDownloadMapping.newFromServer(metadata, now)
                    existing.localState == DownloadLocalState.DELETING ||
                        existing.deletionRequestedAt != null -> return@withLock existing
                    existing.downloadId == metadata.downloadId -> {
                        val serverFailed =
                            metadata.serverStatus == DownloadServerStatus.FAILED ||
                                metadata.serverStatus == DownloadServerStatus.CANCELLED
                        if (serverFailed && existing.relativePath.isNotBlank()) {
                            fileStore.deleteCommitted(
                                existing.serverKey,
                                existing.accountId,
                                existing.relativePath
                            )
                            playbackStates.delete(
                                existing.serverKey,
                                existing.accountId,
                                existing.itemId
                            )
                        }
                        OfflineDownloadMapping.updatedFromServer(existing, metadata, now)
                    }
                    existing.localState == DownloadLocalState.READY &&
                        existing.relativePath.isNotBlank() -> {
                        // M4 single-copy-per-item invariant: keep the committed copy.
                        return@withLock existing
                    }
                    else -> {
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
                }
                if (existing?.downloadId != entity.downloadId ||
                    entity.localState == DownloadLocalState.FAILED
                ) {
                    transfers.invalidateLocked(entity)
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
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock false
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
    }

    suspend fun updateServerState(
        serverKey: String,
        accountId: String,
        itemId: String,
        serverStatus: DownloadServerStatus,
        error: String?,
        expiresAt: Long?,
        readyAt: Long?,
        waitingReason: String?,
        progress: DownloadProgress?,
        hdr: Boolean?,
        deliveredMode: String?,
        subtitleTrackId: String?
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null
            ) {
                return@withLock row
            }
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
                hdr = hdr ?: row.hdr,
                deliveredMode = deliveredMode ?: row.deliveredMode,
                subtitleTrackId = subtitleTrackId ?: row.subtitleTrackId,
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
        error: String?,
        expiresAt: Long?,
        retryDownloadId: String? = null
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            val deleting = row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null
            if (deleting && localState != DownloadLocalState.DELETING) return@withLock row
            if (retryDownloadId != null) {
                if (row.downloadId != retryDownloadId ||
                    row.localState == DownloadLocalState.READY ||
                    row.localState == DownloadLocalState.EXPIRED
                ) {
                    return@withLock row
                }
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
            database.withTransaction {
                downloads.upsert(updated)
                if (
                    localState == DownloadLocalState.FAILED ||
                    localState == DownloadLocalState.EXPIRED ||
                    localState == DownloadLocalState.DELETING
                ) {
                    playbackStates.delete(serverKey, accountId, itemId)
                }
            }
            updated
        }
    }
}

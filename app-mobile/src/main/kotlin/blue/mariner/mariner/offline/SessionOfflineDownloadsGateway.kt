package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.OfflineDeleteOutcome
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.offline.OfflinePlaybackWriter
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/**
 * Production download gateway combining the authenticated core:api downloads
 * boundary with account-scoped offline persistence and unique WorkManager work.
 */
class SessionOfflineDownloadsGateway(
    private val sessionGateway: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
    private val playbackWork: OfflinePlaybackWork,
    private val clock: () -> Long = System::currentTimeMillis
) : OfflineDownloadsGateway {
    private val sync = OfflineDownloadSync(repository, coordinator, queue, clock)
    private val serverActions = ServerDownloadActions(
        sessionGateway,
        repository,
        coordinator,
        queue,
        clock
    )
    private val localActions = LocalDownloadActions(sessionGateway, repository, queue, clock)

    override suspend fun syncServerDownloads(session: Session): OfflineSyncOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return syncFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val fence = sessionGateway.downloadFence(key) ?: return syncUnauthorized()
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return OfflineSyncOutcome.Success(emptySyncResult())
        }
        val client = sessionGateway.downloadClient(fence) ?: return syncUnauthorized()
        val existingRows: List<OfflineDownloadEntity>
        val responses = try {
            val first = client.downloads()
            if (sessionGateway.currentSignOutFence() != fence) return syncUnauthorized()
            if (first.any { it.userId != key.accountId }) {
                return syncFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
            }
            val local = repository.listDownloads(key.serverKey, key.accountId)
            val identities = first.associate { it.id to it.mediaItemId }
            // Removing an earlier row between offset pages can silently skip a download.
            // Confirm the entire identity set before changing files, rows or scheduled work.
            if (local.any { !it.isOriginal && identities[it.downloadId] != it.itemId }) {
                if (sessionGateway.currentSignOutFence() != fence) return syncUnauthorized()
                val confirmed = client.downloads()
                if (sessionGateway.currentSignOutFence() != fence) return syncUnauthorized()
                if (confirmed.any { it.userId != key.accountId }) {
                    return syncFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
                }
                if (confirmed.associate { it.id to it.mediaItemId } != identities) {
                    return syncFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_LIST_CHANGED)
                }
                // A transfer can finish or be cancelled while the second scan is in flight.
                existingRows = repository.listDownloads(key.serverKey, key.accountId)
                val localIds = local.associate { it.itemId to it.downloadId }
                if (existingRows.associate { it.itemId to it.downloadId } != localIds) {
                    return syncFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_LIST_CHANGED)
                }
                confirmed
            } else {
                existingRows = local
                first
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineSyncOutcome.Failure(sessionGateway.downloadFailure(fence, error))
        }
        if (sessionGateway.currentSignOutFence() != fence) return syncUnauthorized()
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return OfflineSyncOutcome.Success(emptySyncResult())
        }
        val metadataList = responses.map { OfflineDownloadMetadataMapper.map(it, key) }
        val result = sync.sync(key, metadataList, existingRows) {
            sessionGateway.currentSignOutFence() == fence
        } ?: return syncUnauthorized()
        val hasDownloads = metadataList.isNotEmpty() || existingRows.any { it.isOriginal }
        if (hasDownloads && sessionGateway.currentSignOutFence() == fence) {
            playbackWork.enqueue(key, refresh = true)
        }
        return OfflineSyncOutcome.Success(result)
    }

    override suspend fun downloadOptions(
        session: Session,
        itemId: String
    ): OfflineDownloadOptionsOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return optionsFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val fence = sessionGateway.downloadFence(key) ?: return optionsUnauthorized()
        val client = sessionGateway.downloadClient(fence) ?: return optionsUnauthorized()
        return try {
            val options = client.downloadOptions(itemId)
            if (sessionGateway.currentSignOutFence() != fence) return optionsUnauthorized()
            OfflineDownloadOptionsOutcome.Success(options)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            OfflineDownloadOptionsOutcome.Failure(sessionGateway.downloadFailure(fence, error))
        }
    }

    override suspend fun requestOriginal(
        session: Session,
        itemId: String,
        title: String
    ): OfflineRequestDownloadOutcome = serverActions.requestOriginal(session, itemId, title)

    override suspend fun requestDownload(
        session: Session,
        itemId: String,
        request: DownloadRequest
    ): OfflineRequestDownloadOutcome = serverActions.requestDownload(session, itemId, request)

    override suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome = serverActions.cancelDownload(session, itemId, downloadId)

    override suspend fun retryDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome = serverActions.retryDownload(session, itemId, downloadId)

    override suspend fun retryLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome = localActions.retryLocalDownload(session, itemId, downloadId)

    override suspend fun cancelLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome = localActions.cancelLocalDownload(session, itemId, downloadId)

    override suspend fun deleteDownload(
        session: Session,
        itemId: String,
        downloadId: String?
    ): OfflineDeleteDownloadOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return deleteFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val fence = sessionGateway.downloadFence(key)
        if (fence == null) {
            return OfflineDeleteDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return deleteFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        val row = repository.findItem(key.serverKey, key.accountId, itemId)
        if (!downloadId.isNullOrBlank() && row?.downloadId != downloadId) {
            return deleteFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND)
        }
        val effectiveId = row?.downloadId?.takeIf { it.isNotBlank() }
            ?: downloadId?.takeIf { it.isNotBlank() }
            ?: ""
        if (row == null && effectiveId.isBlank()) {
            return OfflineDeleteDownloadOutcome.Success(
                OfflineDeleteOutcome(deleted = true, pending = false)
            )
        }
        val outcome = withContext(DownloadCleanupOwner(fence)) {
            coordinator.deleteDownload(key.serverKey, key.accountId, itemId, effectiveId)
        }
        return OfflineDeleteDownloadOutcome.Success(outcome)
    }

    override suspend fun localCopy(session: Session, itemId: String): OfflineLocalCopy? {
        val key = OfflineAccountIdentity.from(session) ?: return null
        if (!isActive(key)) return null
        val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, itemId)
            ?: return null
        val validatedResume = repository.readLocalResume(key.serverKey, key.accountId, itemId)
        val writer = repository.playbackOutbox.open(key.serverKey, key.accountId, itemId)
            ?: return null
        return copy.copy(resume = validatedResume, writer = writer)
    }

    override suspend fun localResume(session: Session, itemId: String): OfflineLocalPlaybackState? {
        val key = OfflineAccountIdentity.from(session) ?: return null
        if (!isActive(key) || itemId.isBlank()) return null
        if (repository.isPurgePending(key.serverKey, key.accountId)) return null
        return repository.readLocalResume(key.serverKey, key.accountId, itemId)
            ?.toLocalPlaybackState()
    }

    override suspend fun saveLocalResume(
        session: Session,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        writer: OfflinePlaybackWriter?
    ): Boolean {
        val key = OfflineAccountIdentity.from(session) ?: return false
        val fence = sessionGateway.downloadFence(key) ?: return false
        val outbox = repository.playbackOutbox
        val owner = writer ?: outbox.open(key.serverKey, key.accountId, itemId) ?: return false
        if (owner.serverKey != key.serverKey ||
            owner.accountId != key.accountId ||
            owner.itemId != itemId ||
            sessionGateway.currentSignOutFence() != fence
        ) {
            return false
        }
        return outbox.saveFromPlayer(
            owner,
            positionSeconds,
            durationSeconds,
            completed,
            // A captured player writer carries a profile-evaluated sample.
            completionEvaluated = writer != null,
            isCurrent = { sessionGateway.currentSignOutFence() == fence },
            schedule = { playbackWork.enqueue(key) }
        )
    }

    override suspend fun clearLocalResume(session: Session, itemId: String): Boolean {
        val key = OfflineAccountIdentity.from(session) ?: return false
        if (!isActive(key) || itemId.isBlank()) return false
        if (repository.isPurgePending(key.serverKey, key.accountId)) return false
        return repository.clearLocalPlaybackState(key.serverKey, key.accountId, itemId)
    }

    override suspend fun pendingPurge(session: Session): Boolean {
        val key = OfflineAccountIdentity.from(session) ?: return false
        if (!isActive(key)) return false
        return repository.isPurgePending(key.serverKey, key.accountId)
    }

    override fun observePendingPurge(session: Session): Flow<Boolean> {
        val key = OfflineAccountIdentity.from(session) ?: return flowOf(false)
        if (!isActive(key)) return flowOf(false)
        return repository.observePurgePending(key.serverKey, key.accountId)
    }

    override fun observeDownloads(session: Session): Flow<List<OfflineDownloadEntity>> {
        val key = OfflineAccountIdentity.from(session) ?: return flowOf(emptyList())
        if (!isActive(key)) return flowOf(emptyList())
        return repository.observeDownloads(key.serverKey, key.accountId)
    }

    override suspend fun restoreLocalCatalogue(session: Session): OfflineRestoreResult {
        val key = OfflineAccountIdentity.from(session) ?: return emptyRestore()
        val fence = sessionGateway.downloadFence(key) ?: return emptyRestore()
        val restored = coordinator.restoreLocalCatalogue(key.serverKey, key.accountId)
        if (restored.pendingPurge) return restored
        // A process can die between the Room commit and WorkManager enqueue.
        // KEEP preserves existing work. Cancelled or interrupted rows require explicit retry.
        for (row in repository.listDownloads(key.serverKey, key.accountId)) {
            if (!row.isOriginal || row.localState != DownloadLocalState.QUEUED) continue
            if (sessionGateway.currentSignOutFence() != fence) return restored
            coordinator.enqueue(
                DownloadWorkRequest(
                    key.serverKey,
                    key.accountId,
                    row.itemId,
                    row.downloadId,
                    row.container
                )
            )
        }
        if (repository.playbackOutbox.pending(key.serverKey, key.accountId).isNotEmpty() &&
            sessionGateway.currentSignOutFence() == fence
        ) {
            playbackWork.enqueue(key)
        }
        return restored
    }

    override suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflineRetrySummary(0, 0)
        val fence = sessionGateway.downloadFence(key) ?: return OfflineRetrySummary(0, 0)
        return withContext(DownloadCleanupOwner(fence)) { coordinator.retryPendingDeletions() }
    }

    override suspend fun signOutPurge(session: Session): OfflinePurgeOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflinePurgeOutcome(complete = false, localCleanupPending = false)
        return coordinator.signOutPurge(key.serverKey, key.accountId)
    }

    private fun isActive(key: OfflineAccountKey): Boolean = OfflineAccountIdentity.matches(
        sessionGateway.session.value,
        key.serverKey,
        key.accountId
    )

    private fun optionsUnauthorized() = OfflineDownloadOptionsOutcome.Failure(
        OfflineDownloadFailure.Api(MarinerError.Unauthorized())
    )

    private fun emptySyncResult(): OfflineSyncResult = OfflineSyncResult(
        upserted = 0,
        enqueued = 0,
        cancelledWork = 0,
        removedStale = 0
    )

    private fun syncUnauthorized(): OfflineSyncOutcome = OfflineSyncOutcome.Failure(
        OfflineDownloadFailure.Api(MarinerError.Unauthorized())
    )

    private fun syncFailure(code: String): OfflineSyncOutcome =
        OfflineSyncOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun optionsFailure(code: String): OfflineDownloadOptionsOutcome =
        OfflineDownloadOptionsOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun deleteFailure(code: String): OfflineDeleteDownloadOutcome =
        OfflineDeleteDownloadOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun emptyRestore(): OfflineRestoreResult = OfflineRestoreResult(
        ready = emptyList(),
        removedItemIds = emptyList(),
        pendingDeletionItemIds = emptyList(),
        pendingPurge = false
    )
}

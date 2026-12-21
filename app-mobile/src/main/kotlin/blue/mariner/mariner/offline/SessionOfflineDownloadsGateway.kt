package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.OfflineDeleteOutcome
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Production download gateway combining the authenticated core:api downloads
 * boundary with account-scoped offline persistence and unique WorkManager work.
 */
class SessionOfflineDownloadsGateway(
    private val sessionGateway: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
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
        if (!isActive(key)) return syncUnauthorized()
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return OfflineSyncOutcome.Success(emptySyncResult())
        }
        val client = activeClient(key) ?: return syncUnauthorized()
        val responses = try {
            client.downloads()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineSyncOutcome.Failure(handleApiFailure(error))
        }
        if (!isActive(key)) return syncUnauthorized()
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return OfflineSyncOutcome.Success(emptySyncResult())
        }
        val valid = responses.filter { it.id.isNotBlank() && it.mediaItemId.isNotBlank() }
        if (valid.any { it.userId != key.accountId }) {
            return syncFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
        }
        val metadataList = valid.map { OfflineDownloadMetadataMapper.map(it, key) }
        return OfflineSyncOutcome.Success(sync.sync(key, metadataList))
    }

    override suspend fun downloadOptions(
        session: Session,
        itemId: String
    ): OfflineDownloadOptionsOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return optionsFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val client = activeClient(key)
            ?: return OfflineDownloadOptionsOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        return try {
            OfflineDownloadOptionsOutcome.Success(client.downloadOptions(itemId))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            OfflineDownloadOptionsOutcome.Failure(handleApiFailure(error))
        }
    }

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
        if (!isActive(key)) {
            return OfflineDeleteDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return deleteFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        val row = repository.findItem(key.serverKey, key.accountId, itemId)
        val effectiveId = row?.downloadId?.takeIf { it.isNotBlank() }
            ?: downloadId?.takeIf { it.isNotBlank() }
            ?: ""
        if (row == null && effectiveId.isBlank()) {
            return OfflineDeleteDownloadOutcome.Success(
                OfflineDeleteOutcome(deleted = true, pending = false)
            )
        }
        val outcome = coordinator.deleteDownload(
            key.serverKey,
            key.accountId,
            itemId,
            effectiveId
        )
        return OfflineDeleteDownloadOutcome.Success(outcome)
    }

    override suspend fun localCopy(session: Session, itemId: String): OfflineLocalCopy? {
        val key = OfflineAccountIdentity.from(session) ?: return null
        if (!isActive(key)) return null
        val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, itemId)
            ?: return null
        val validatedResume = repository.readLocalResume(key.serverKey, key.accountId, itemId)
        return copy.copy(resume = validatedResume)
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
        completed: Boolean
    ): Boolean {
        val key = OfflineAccountIdentity.from(session) ?: return false
        if (!isActive(key) || itemId.isBlank()) return false
        if (repository.isPurgePending(key.serverKey, key.accountId)) return false
        return repository.saveLocalPlaybackState(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = itemId,
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            completed = completed
        ) != null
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
        if (!isActive(key)) return emptyRestore()
        return coordinator.restoreLocalCatalogue(key.serverKey, key.accountId)
    }

    override suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflineRetrySummary(0, 0)
        if (!isActive(key)) return OfflineRetrySummary(0, 0)
        return coordinator.retryPendingDeletions()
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

    private fun activeClient(key: OfflineAccountKey): MarinerApiClient? =
        if (isActive(key)) sessionGateway.authenticatedClient() else null

    private suspend fun handleApiFailure(error: MarinerError): OfflineDownloadFailure {
        if (error is MarinerError.Unauthorized) {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The store clears in-memory state before surfacing this error.
            }
        }
        return OfflineDownloadFailure.Api(error)
    }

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

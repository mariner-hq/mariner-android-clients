package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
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
import java.util.UUID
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

    override suspend fun syncServerDownloads(session: Session): OfflineSyncOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return failure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val client = activeClient(key)
            ?: return OfflineSyncOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        val responses = try {
            client.downloads()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineSyncOutcome.Failure(handleApiFailure(error))
        }
        if (!isActive(key)) {
            return OfflineSyncOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val metadataList = responses
            .filter { it.id.isNotBlank() && it.mediaItemId.isNotBlank() }
            .distinctBy { it.mediaItemId }
            .map { OfflineDownloadMetadataMapper.map(it, key) }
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
    ): OfflineRequestDownloadOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return requestFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val client = activeClient(key)
            ?: return OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        val response = try {
            client.requestDownload(itemId, request)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineRequestDownloadOutcome.Failure(handleApiFailure(error))
        }
        if (!isActive(key)) {
            return OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        if (metadata.itemId.isBlank() || metadata.downloadId.isBlank()) {
            return requestFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        val row = repository.upsertServerDownload(metadata)
        if (
            existing != null &&
            existing.downloadId.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        ) {
            coordinator.cancel(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                existing.downloadId
            )
        }
        val workRequest = DownloadWorkRequest(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = metadata.itemId,
            downloadId = metadata.downloadId,
            container = metadata.container
        )
        val expired = metadata.expiresAt?.let { it <= clock() } == true
        var workId: UUID? = null
        val latest: OfflineDownloadEntity
        when {
            row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = row
            }
            expired -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.EXPIRED,
                    error = ERROR_EXPIRED
                ) ?: row
            }
            metadata.serverStatus == DownloadServerStatus.READY -> {
                val copy = repository.lookupLocalCopy(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId
                )
                if (copy != null && copy.downloadId == metadata.downloadId) {
                    latest = row
                } else {
                    if (row.localState != DownloadLocalState.QUEUED) {
                        repository.updateLocalState(
                            key.serverKey,
                            key.accountId,
                            metadata.itemId,
                            DownloadLocalState.QUEUED,
                            error = ""
                        )
                    }
                    workId = coordinator.enqueue(workRequest)
                    latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
                        ?: row
                }
            }
            metadata.serverStatus == DownloadServerStatus.FAILED ||
                metadata.serverStatus == DownloadServerStatus.CANCELLED -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
            }
            else -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                if (row.localState != DownloadLocalState.QUEUED) {
                    repository.updateLocalState(
                        key.serverKey,
                        key.accountId,
                        metadata.itemId,
                        DownloadLocalState.QUEUED,
                        error = ""
                    )
                }
                latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
            }
        }
        return OfflineRequestDownloadOutcome.Accepted(latest, workId)
    }

    override suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (downloadId.isBlank()) {
            return actionFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        val client = activeClient(key)
            ?: return OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        val response = try {
            client.cancelDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(handleApiFailure(error))
        }
        if (!isActive(key)) {
            return OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        if (
            existing != null &&
            existing.downloadId.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        ) {
            coordinator.cancel(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                existing.downloadId
            )
        }
        val row = repository.upsertServerDownload(metadata)
        coordinator.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
        val latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
        return OfflineDownloadActionOutcome.Success(latest)
    }

    override suspend fun retryDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (downloadId.isBlank()) {
            return actionFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        val client = activeClient(key)
            ?: return OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        val response = try {
            client.retryDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(handleApiFailure(error))
        }
        if (!isActive(key)) {
            return OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        if (
            existing != null &&
            existing.downloadId.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        ) {
            coordinator.cancel(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                existing.downloadId
            )
        }
        val row = repository.upsertServerDownload(metadata)
        val workRequest = DownloadWorkRequest(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = metadata.itemId,
            downloadId = metadata.downloadId,
            container = metadata.container
        )
        val expired = metadata.expiresAt?.let { it <= clock() } == true
        var workId: UUID? = null
        val latest: OfflineDownloadEntity
        when {
            row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = row
            }
            expired -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.EXPIRED,
                    error = ERROR_EXPIRED
                ) ?: row
            }
            metadata.serverStatus == DownloadServerStatus.READY -> {
                val copy = repository.lookupLocalCopy(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId
                )
                if (copy != null && copy.downloadId == metadata.downloadId) {
                    latest = row
                } else {
                    workId = coordinator.retry(workRequest)
                    latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
                        ?: row
                }
            }
            metadata.serverStatus == DownloadServerStatus.FAILED ||
                metadata.serverStatus == DownloadServerStatus.CANCELLED -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
            }
            else -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.QUEUED,
                    error = ""
                )
                latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
            }
        }
        return OfflineDownloadActionOutcome.Success(latest, workId)
    }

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
        return repository.lookupLocalCopy(key.serverKey, key.accountId, itemId)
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

    override suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary =
        coordinator.retryPendingDeletions()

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

    private fun failure(code: String): OfflineSyncOutcome =
        OfflineSyncOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun optionsFailure(code: String): OfflineDownloadOptionsOutcome =
        OfflineDownloadOptionsOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun requestFailure(code: String): OfflineRequestDownloadOutcome =
        OfflineRequestDownloadOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun actionFailure(code: String): OfflineDownloadActionOutcome =
        OfflineDownloadActionOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun deleteFailure(code: String): OfflineDeleteDownloadOutcome =
        OfflineDeleteDownloadOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun emptyRestore(): OfflineRestoreResult = OfflineRestoreResult(
        ready = emptyList(),
        removedItemIds = emptyList(),
        pendingDeletionItemIds = emptyList(),
        pendingPurge = false
    )

    private companion object {
        const val ERROR_EXPIRED = "expired"
    }
}

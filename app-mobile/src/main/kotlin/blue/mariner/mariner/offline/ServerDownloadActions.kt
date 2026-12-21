package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** Server preparation and explicit download record actions over the core:api boundary. */
internal class ServerDownloadActions(
    private val sessionGateway: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
    private val clock: () -> Long
) {
    suspend fun requestDownload(
        session: Session,
        itemId: String,
        request: DownloadRequest
    ): OfflineRequestDownloadOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
            )
        gate(key)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
        val client = client(key)
            ?: return requestUnauthorized()
        val response = try {
            client.requestDownload(itemId, request)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineRequestDownloadOutcome.Failure(handleApiFailure(error))
        }
        gate(key)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
        if (response.userId != key.accountId) {
            return requestFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        if (metadata.itemId.isBlank() || metadata.downloadId.isBlank()) {
            return requestFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        val preservedReady = existing != null &&
            existing.localState == DownloadLocalState.READY &&
            existing.relativePath.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        val row = repository.upsertServerDownload(metadata)
            ?: return requestFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        if (preservedReady) {
            cancelOldWork(key, existing, metadata)
            coordinator.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
            return OfflineRequestDownloadOutcome.Accepted(row, workId = null)
        }
        cancelOldWork(key, existing, metadata)
        return when (val applied = applyServerResponse(key, metadata, row, retry = false)) {
            is ServerApply.Success -> OfflineRequestDownloadOutcome.Accepted(
                applied.download,
                applied.workId
            )
            is ServerApply.Failure -> OfflineRequestDownloadOutcome.Failure(applied.failure)
        }
    }

    suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (downloadId.isBlank()) {
            return actionFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        gate(key)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        val client = client(key) ?: return actionUnauthorized()
        val response = try {
            client.cancelDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(handleApiFailure(error))
        }
        gate(key)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        if (response.userId != key.accountId) {
            return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        val row = repository.upsertServerDownload(metadata)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        cancelOldWork(key, existing, metadata)
        coordinator.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
        val latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
        return OfflineDownloadActionOutcome.Success(latest)
    }

    suspend fun retryDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        if (downloadId.isBlank()) {
            return actionFailure(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED)
        }
        gate(key)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        val client = client(key) ?: return actionUnauthorized()
        val response = try {
            client.retryDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(handleApiFailure(error))
        }
        gate(key)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        if (response.userId != key.accountId) {
            return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        val preservedReady = existing != null &&
            existing.localState == DownloadLocalState.READY &&
            existing.relativePath.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        val row = repository.upsertServerDownload(metadata)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        if (preservedReady) {
            cancelOldWork(key, existing, metadata)
            coordinator.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
            return OfflineDownloadActionOutcome.Success(row)
        }
        cancelOldWork(key, existing, metadata)
        return when (val applied = applyServerResponse(key, metadata, row, retry = true)) {
            is ServerApply.Success -> OfflineDownloadActionOutcome.Success(
                applied.download,
                applied.workId
            )
            is ServerApply.Failure -> OfflineDownloadActionOutcome.Failure(applied.failure)
        }
    }

    private suspend fun applyServerResponse(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        row: OfflineDownloadEntity,
        retry: Boolean
    ): ServerApply {
        val request = DownloadWorkRequest(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = metadata.itemId,
            downloadId = metadata.downloadId,
            container = metadata.container
        )
        val expired = metadata.expiresAt?.let { it <= clock() } == true
        return when {
            row.localState == DownloadLocalState.DELETING ||
                row.deletionRequestedAt != null -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                ServerApply.Success(row, workId = null)
            }
            expired -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                val latest = repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.EXPIRED,
                    error = ERROR_EXPIRED
                ) ?: return ServerApply.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
                )
                ServerApply.Success(latest, workId = null)
            }
            metadata.serverStatus == DownloadServerStatus.READY -> {
                applyReady(key, metadata, row, request, retry)
            }
            metadata.serverStatus == DownloadServerStatus.FAILED ||
                metadata.serverStatus == DownloadServerStatus.CANCELLED -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                val latest =
                    repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: row
                ServerApply.Success(latest, workId = null)
            }
            else -> {
                coordinator.cancel(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    metadata.downloadId
                )
                val latest = if (row.localState != DownloadLocalState.QUEUED) {
                    repository.updateLocalState(
                        key.serverKey,
                        key.accountId,
                        metadata.itemId,
                        DownloadLocalState.QUEUED,
                        error = ""
                    ) ?: return ServerApply.Failure(
                        OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
                    )
                } else {
                    row
                }
                ServerApply.Success(latest, workId = null)
            }
        }
    }

    private suspend fun applyReady(
        key: OfflineAccountKey,
        metadata: OfflineDownloadMetadata,
        row: OfflineDownloadEntity,
        request: DownloadWorkRequest,
        retry: Boolean
    ): ServerApply {
        val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, metadata.itemId)
        if (copy != null) {
            if (copy.downloadId == metadata.downloadId) {
                val latest = if (row.localState != DownloadLocalState.READY) {
                    repository.updateLocalState(
                        key.serverKey,
                        key.accountId,
                        metadata.itemId,
                        DownloadLocalState.READY,
                        error = ""
                    ) ?: return ServerApply.Failure(
                        OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
                    )
                } else {
                    row
                }
                return ServerApply.Success(latest, workId = null)
            }
            coordinator.cancel(key.serverKey, key.accountId, metadata.itemId, metadata.downloadId)
            return ServerApply.Success(row, workId = null)
        }
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return ServerApply.Failure(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
            )
        }
        if (retry) {
            val updated = if (row.localState != DownloadLocalState.QUEUED ||
                row.error.isNotEmpty()
            ) {
                repository.updateLocalState(
                    key.serverKey,
                    key.accountId,
                    metadata.itemId,
                    DownloadLocalState.QUEUED,
                    error = ""
                ) ?: return ServerApply.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
                )
            } else {
                row
            }
            val workId = coordinator.retry(request)
            val latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
                ?: updated
            return ServerApply.Success(latest, workId)
        }
        val queued = if (row.localState != DownloadLocalState.QUEUED) {
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                metadata.itemId,
                DownloadLocalState.QUEUED,
                error = ""
            ) ?: return ServerApply.Failure(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
            )
        } else {
            row
        }
        val workId = coordinator.enqueue(request)
        val latest = repository.findItem(key.serverKey, key.accountId, metadata.itemId) ?: queued
        return ServerApply.Success(latest, workId)
    }

    private fun cancelOldWork(
        key: OfflineAccountKey,
        existing: OfflineDownloadEntity?,
        metadata: OfflineDownloadMetadata
    ) {
        if (
            existing != null &&
            existing.downloadId.isNotBlank() &&
            existing.downloadId != metadata.downloadId
        ) {
            queue.cancel(key.serverKey, key.accountId, metadata.itemId, existing.downloadId)
        }
    }

    private suspend fun gate(key: OfflineAccountKey): OfflineDownloadFailure? {
        if (!isActive(key)) return OfflineDownloadFailure.Api(MarinerError.Unauthorized())
        if (repository.isPurgePending(key.serverKey, key.accountId)) {
            return OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        return null
    }

    private fun client(key: OfflineAccountKey): MarinerApiClient? =
        if (isActive(key)) sessionGateway.authenticatedClient() else null

    private fun isActive(key: OfflineAccountKey): Boolean = OfflineAccountIdentity.matches(
        sessionGateway.session.value,
        key.serverKey,
        key.accountId
    )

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

    private fun requestUnauthorized(): OfflineRequestDownloadOutcome =
        OfflineRequestDownloadOutcome.Failure(
            OfflineDownloadFailure.Api(MarinerError.Unauthorized())
        )

    private fun actionUnauthorized(): OfflineDownloadActionOutcome =
        OfflineDownloadActionOutcome.Failure(
            OfflineDownloadFailure.Api(MarinerError.Unauthorized())
        )

    private fun requestFailure(code: String): OfflineRequestDownloadOutcome =
        OfflineRequestDownloadOutcome.Failure(OfflineDownloadFailure.Local(code))

    private fun actionFailure(code: String): OfflineDownloadActionOutcome =
        OfflineDownloadActionOutcome.Failure(OfflineDownloadFailure.Local(code))

    private sealed interface ServerApply {
        data class Success(val download: OfflineDownloadEntity, val workId: UUID?) : ServerApply

        data class Failure(val failure: OfflineDownloadFailure) : ServerApply
    }

    private companion object {
        const val ERROR_EXPIRED = "expired"
    }
}

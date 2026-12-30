package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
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
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Server preparation and explicit download record actions over the core:api boundary. */
internal class ServerDownloadActions(
    private val sessionGateway: SessionGateway,
    private val repository: OfflineDownloadRepository,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
    private val clock: () -> Long
) {
    suspend fun requestOriginal(
        session: Session,
        itemId: String,
        title: String
    ): OfflineRequestDownloadOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return requestFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
        val fence = sessionGateway.downloadFence(key) ?: return requestUnauthorized()
        gate(key, fence)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
        if (itemId.isBlank() || repository.findItem(key.serverKey, key.accountId, itemId) != null) {
            return requestFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
        val client = sessionGateway.downloadClient(fence) ?: return requestUnauthorized()
        val original = try {
            client.downloadOptions(itemId).original
        } catch (error: MarinerError) {
            return OfflineRequestDownloadOutcome.Failure(
                sessionGateway.downloadFailure(fence, error)
            )
        }
        gate(key, fence)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
        if (original == null || original.sizeBytes <= 0) {
            return requestFailure(OfflineDownloadLocalErrorCodes.SERVER_NOT_READY)
        }
        val metadata = OfflineDownloadMetadata(
            serverKey = key.serverKey,
            accountId = key.accountId,
            itemId = itemId,
            downloadId = "original-${UUID.randomUUID()}",
            title = title.ifBlank { itemId },
            container = original.container.orEmpty(),
            videoCodec = original.videoCodec.orEmpty(),
            audioCodec = original.audioCodec.orEmpty(),
            serverStatus = DownloadServerStatus.READY,
            expectedSizeBytes = original.sizeBytes,
            finalSizeBytes = original.sizeBytes,
            isOriginal = true
        )
        // Once inserted, finish scheduling or remove this exact row if the login changed.
        return withContext(NonCancellable) {
            val row = repository.enqueueOriginal(metadata)
                ?: return@withContext requestFailure(
                    OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE
                )
            if (sessionGateway.currentSignOutFence() != fence) {
                repository.deleteMatchingDownload(
                    key.serverKey,
                    key.accountId,
                    itemId,
                    downloadId = row.downloadId
                )
                return@withContext requestUnauthorized()
            }
            val work = DownloadWorkRequest(
                key.serverKey,
                key.accountId,
                itemId,
                row.downloadId,
                row.container
            )
            OfflineRequestDownloadOutcome.Accepted(row, coordinator.enqueue(work))
        }
    }

    suspend fun requestDownload(
        session: Session,
        itemId: String,
        request: DownloadRequest
    ): OfflineRequestDownloadOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflineRequestDownloadOutcome.Failure(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
            )
        val fence = sessionGateway.downloadFence(key) ?: return requestUnauthorized()
        gate(key, fence)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
        if (repository.findItem(key.serverKey, key.accountId, itemId)?.isOriginal == true) {
            return requestFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
        val client = sessionGateway.downloadClient(fence)
            ?: return requestUnauthorized()
        val response = try {
            client.requestDownload(itemId, request)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineRequestDownloadOutcome.Failure(
                sessionGateway.downloadFailure(fence, error)
            )
        }
        gate(key, fence)?.let { return OfflineRequestDownloadOutcome.Failure(it) }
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
        if (row.isOriginal) {
            return requestFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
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
        val fence = sessionGateway.downloadFence(key) ?: return actionUnauthorized()
        gate(key, fence)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        if (repository.findItem(key.serverKey, key.accountId, itemId)?.isOriginal == true) {
            return actionFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
        val client = sessionGateway.downloadClient(fence) ?: return actionUnauthorized()
        val response = try {
            client.cancelDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(
                sessionGateway.downloadFailure(fence, error)
            )
        }
        gate(key, fence)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        if (response.userId != key.accountId) {
            return actionFailure(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH)
        }
        val metadata = OfflineDownloadMetadataMapper.map(response, key)
        val existing = repository.findItem(key.serverKey, key.accountId, metadata.itemId)
        val row = repository.upsertServerDownload(metadata)
            ?: return actionFailure(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        if (row.isOriginal) return actionFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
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
        val fence = sessionGateway.downloadFence(key) ?: return actionUnauthorized()
        gate(key, fence)?.let { return OfflineDownloadActionOutcome.Failure(it) }
        if (repository.findItem(key.serverKey, key.accountId, itemId)?.isOriginal == true) {
            return actionFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
        }
        val client = sessionGateway.downloadClient(fence) ?: return actionUnauthorized()
        val response = try {
            client.retryDownload(downloadId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            return OfflineDownloadActionOutcome.Failure(
                sessionGateway.downloadFailure(fence, error)
            )
        }
        gate(key, fence)?.let { return OfflineDownloadActionOutcome.Failure(it) }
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
        if (row.isOriginal) return actionFailure(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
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
                    error = ERROR_EXPIRED,
                    expectedDownloadId = metadata.downloadId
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
                        error = "",
                        expectedDownloadId = metadata.downloadId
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
                        error = "",
                        expectedDownloadId = metadata.downloadId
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
                    error = "",
                    expectedDownloadId = metadata.downloadId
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
                error = "",
                expectedDownloadId = metadata.downloadId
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

    private suspend fun gate(
        key: OfflineAccountKey,
        fence: SessionSignOutFence
    ): OfflineDownloadFailure? {
        val pending = repository.isPurgePending(key.serverKey, key.accountId)
        if (sessionGateway.currentSignOutFence() != fence) {
            return OfflineDownloadFailure.Api(MarinerError.Unauthorized())
        }
        if (pending) {
            return OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING)
        }
        return null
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

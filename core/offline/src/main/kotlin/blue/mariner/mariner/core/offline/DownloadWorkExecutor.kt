package blue.mariner.mariner.core.offline

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Testable worker execution loop. Verifies session ownership before starting,
 * before committing staged bytes and before publishing the ready row, and
 * removes staging or committed files on cancellation or failure.
 */
class DownloadWorkExecutor(
    private val runtime: DownloadWorkRuntime,
    private val isCancelled: () -> Boolean = { false }
) {
    suspend fun execute(request: DownloadWorkRequest): DownloadWorkOutcome {
        checkActive()
        if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
            return DownloadWorkOutcome.StaleSession()
        }
        val repository = runtime.repository
        if (repository.findItem(request.serverKey, request.accountId, request.itemId) == null) {
            return DownloadWorkOutcome.Failed(ERROR_DOWNLOAD_NOT_FOUND)
        }
        // Acquire the staging handle before observing cancellation so finally always owns it.
        val staged = withContext(NonCancellable) {
            repository.transfers.begin(
                request.serverKey,
                request.accountId,
                request.itemId,
                request.downloadId,
                request.container,
                worker = true
            )
        } ?: return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        var error: String? = OfflineDownloadErrorCodes.DOWNLOAD_FAILED
        val owned: Boolean
        val outcome = try {
            checkActive()
            val result = transfer(request, staged)
            error = when (result) {
                is DownloadWorkOutcome.Completed -> null
                is DownloadWorkOutcome.Failed -> result.errorCode
                is DownloadWorkOutcome.Retry -> result.errorCode
                is DownloadWorkOutcome.StaleSession -> result.errorCode
            }
            result
        } catch (cancellation: CancellationException) {
            error = OfflineDownloadErrorCodes.CANCELLED
            throw cancellation
        } catch (_: Exception) {
            DownloadWorkOutcome.Failed(OfflineDownloadErrorCodes.DOWNLOAD_FAILED)
        } finally {
            owned = withContext(NonCancellable) { repository.transfers.finish(staged, error) }
        }
        return if (owned) outcome else DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
    }

    private suspend fun transfer(
        request: DownloadWorkRequest,
        staged: OfflineStagedDownload
    ): DownloadWorkOutcome {
        val transfers = runtime.repository.transfers
        val row = staged.row
        val bytesWritten = try {
            runtime.transport.download(
                request = DownloadTransportRequest(
                    serverKey = request.serverKey,
                    accountId = request.accountId,
                    itemId = request.itemId,
                    downloadId = request.downloadId,
                    container = staged.container,
                    expectedSizeBytes = row.finalSizeBytes.takeIf { it > 0 }
                        ?: row.expectedSizeBytes,
                    isOriginal = row.isOriginal
                ),
                destination = staged.stagedFile.stagingFile,
                onProgress = { progress ->
                    checkActive()
                    transfers.progress(staged, progress)
                }
            )
        } catch (failure: DownloadTransferException) {
            return if (failure.retryable) {
                DownloadWorkOutcome.Retry(failure.errorCode)
            } else {
                DownloadWorkOutcome.Failed(failure.errorCode)
            }
        }
        checkActive()
        val actualSize = staged.stagedFile.stagingFile.length()
        if (bytesWritten != actualSize ||
            (row.finalSizeBytes > 0 && actualSize != row.finalSizeBytes)
        ) {
            return DownloadWorkOutcome.Failed(OfflineDownloadErrorCodes.SIZE_MISMATCH)
        }
        if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
            return DownloadWorkOutcome.StaleSession()
        }
        val committed = transfers.commit(staged)
            ?: return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        checkActive()
        if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
            return DownloadWorkOutcome.StaleSession()
        }
        val ready = transfers.publish(
            request.serverKey,
            request.accountId,
            request.itemId,
            request.downloadId,
            committed.relativePath,
            committed.sizeBytes,
            staged
        ) ?: return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        checkActive()
        if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
            return DownloadWorkOutcome.StaleSession()
        }
        return DownloadWorkOutcome.Completed(ready)
    }

    private suspend fun checkActive() {
        coroutineContext.ensureActive()
        if (isCancelled()) {
            throw CancellationException("Download work cancelled")
        }
    }

    companion object {
        internal const val ERROR_DOWNLOAD_NOT_FOUND = "download_not_found"
        internal const val ERROR_STALE_REQUEST = "stale_request"
    }
}

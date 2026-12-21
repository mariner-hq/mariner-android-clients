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
        val row = repository.findItem(
            request.serverKey,
            request.accountId,
            request.itemId
        ) ?: return DownloadWorkOutcome.Failed(ERROR_DOWNLOAD_NOT_FOUND)
        if (row.downloadId != request.downloadId) {
            return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        }
        if (
            row.localState == DownloadLocalState.DELETING ||
            row.deletionRequestedAt != null
        ) {
            return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        }
        val staged = repository.beginDownload(
            request.serverKey,
            request.accountId,
            request.itemId,
            request.downloadId,
            request.container.ifBlank { row.container }
        ) ?: return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
        var committed: CommittedDownloadFile? = null
        var published: OfflineDownloadEntity? = null
        try {
            val bytesWritten = try {
                runtime.transport.download(
                    request = DownloadTransportRequest(
                        serverKey = request.serverKey,
                        accountId = request.accountId,
                        itemId = request.itemId,
                        downloadId = request.downloadId,
                        container = staged.container,
                        expectedSizeBytes = row.finalSizeBytes.takeIf { it > 0 }
                            ?: row.expectedSizeBytes
                    ),
                    destination = staged.stagedFile.stagingFile,
                    onProgress = { progress ->
                        checkActive()
                        repository.updateProgress(
                            request.serverKey,
                            request.accountId,
                            request.itemId,
                            DownloadProgress(
                                done = progress.doneBytes,
                                total = progress.totalBytes,
                                percent = progress.percent,
                                rate = progress.rateBytesPerSecond,
                                unit = "bytes"
                            )
                        )
                    }
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: DownloadTransferException) {
                return failTransfer(request, staged, failure.errorCode, failure.retryable)
            } catch (_: Exception) {
                return failTransfer(
                    request,
                    staged,
                    OfflineDownloadErrorCodes.DOWNLOAD_FAILED,
                    retryable = false
                )
            }
            checkActive()
            val actualSize = staged.stagedFile.stagingFile.length()
            if (bytesWritten < 0 || bytesWritten != actualSize) {
                return failTransfer(
                    request,
                    staged,
                    OfflineDownloadErrorCodes.SIZE_MISMATCH,
                    retryable = false
                )
            }
            if (row.finalSizeBytes > 0 && actualSize != row.finalSizeBytes) {
                return failTransfer(
                    request,
                    staged,
                    OfflineDownloadErrorCodes.SIZE_MISMATCH,
                    retryable = false
                )
            }
            if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
                withContext(NonCancellable) {
                    repository.abortStagedDownload(staged)
                    repository.markDownloadFailed(
                        request.serverKey,
                        request.accountId,
                        request.itemId,
                        request.downloadId,
                        OfflineDownloadErrorCodes.SESSION_INACTIVE
                    )
                }
                return DownloadWorkOutcome.StaleSession()
            }
            val committedFile = repository.commitStagedDownload(staged)
                ?: return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
            committed = committedFile
            checkActive()
            if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
                withContext(NonCancellable) {
                    repository.discardCommittedDownload(
                        request.serverKey,
                        request.accountId,
                        committedFile.relativePath
                    )
                    repository.markDownloadFailed(
                        request.serverKey,
                        request.accountId,
                        request.itemId,
                        request.downloadId,
                        OfflineDownloadErrorCodes.SESSION_INACTIVE
                    )
                }
                committed = null
                return DownloadWorkOutcome.StaleSession()
            }
            val ready = repository.publishCommittedDownload(
                request.serverKey,
                request.accountId,
                request.itemId,
                request.downloadId,
                committedFile.relativePath,
                committedFile.sizeBytes
            )
            if (ready == null) {
                withContext(NonCancellable) {
                    repository.discardCommittedDownload(
                        request.serverKey,
                        request.accountId,
                        committedFile.relativePath
                    )
                }
                committed = null
                return DownloadWorkOutcome.Failed(ERROR_STALE_REQUEST)
            }
            checkActive()
            if (!runtime.isSessionActive(request.serverKey, request.accountId)) {
                withContext(NonCancellable) {
                    repository.discardCommittedDownload(
                        request.serverKey,
                        request.accountId,
                        ready.relativePath
                    )
                    repository.markDownloadFailed(
                        request.serverKey,
                        request.accountId,
                        request.itemId,
                        request.downloadId,
                        OfflineDownloadErrorCodes.SESSION_INACTIVE
                    )
                }
                committed = null
                return DownloadWorkOutcome.StaleSession()
            }
            published = ready
            committed = null
            return DownloadWorkOutcome.Completed(ready)
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                cleanupFailedWork(
                    request,
                    staged,
                    committed,
                    published,
                    OfflineDownloadErrorCodes.CANCELLED
                )
            }
            throw cancellation
        } catch (_: Exception) {
            withContext(NonCancellable) {
                cleanupFailedWork(
                    request,
                    staged,
                    committed,
                    published,
                    OfflineDownloadErrorCodes.DOWNLOAD_FAILED
                )
            }
            return DownloadWorkOutcome.Failed(OfflineDownloadErrorCodes.DOWNLOAD_FAILED)
        }
    }

    private suspend fun failTransfer(
        request: DownloadWorkRequest,
        staged: OfflineStagedDownload,
        errorCode: String,
        retryable: Boolean
    ): DownloadWorkOutcome {
        withContext(NonCancellable) {
            runtime.repository.abortStagedDownload(staged)
            runtime.repository.markDownloadFailed(
                request.serverKey,
                request.accountId,
                request.itemId,
                request.downloadId,
                errorCode
            )
        }
        return if (retryable) {
            DownloadWorkOutcome.Retry(errorCode)
        } else {
            DownloadWorkOutcome.Failed(errorCode)
        }
    }

    private suspend fun cleanupFailedWork(
        request: DownloadWorkRequest,
        staged: OfflineStagedDownload,
        committed: CommittedDownloadFile?,
        published: OfflineDownloadEntity?,
        errorCode: String
    ) {
        runtime.repository.abortStagedDownload(staged)
        if (committed != null && published == null) {
            runtime.repository.discardCommittedDownload(
                request.serverKey,
                request.accountId,
                committed.relativePath
            )
        }
        if (published == null) {
            runtime.repository.markDownloadFailed(
                request.serverKey,
                request.accountId,
                request.itemId,
                request.downloadId,
                errorCode
            )
        }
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

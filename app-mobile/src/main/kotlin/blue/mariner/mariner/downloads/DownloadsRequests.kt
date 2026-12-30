package blue.mariner.mariner.downloads

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.offline.OfflineDeleteDownloadOutcome
import blue.mariner.mariner.offline.OfflineDownloadActionOutcome
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineSyncOutcome
import kotlinx.coroutines.CancellationException

/** Runs requests for the captured session. Only the ViewModel publishes results. */
internal class DownloadsRequests(
    private val gateway: OfflineDownloadsGateway,
    private val clock: DownloadsClock
) {
    data class RefreshResult(val pendingPurge: Boolean, val failure: OfflineDownloadFailure?)

    suspend fun refresh(
        session: Session,
        wasPending: Boolean,
        onCatalogueReady: () -> Unit = {},
        isCurrent: () -> Boolean = { true }
    ): RefreshResult {
        // Keep the last known purge state even if the next restore or sync fails.
        var pending = wasPending
        val failure = requestFailure {
            if (!isCurrent()) return@requestFailure null
            if (wasPending) gateway.retryPendingDeletions(session)
            if (!isCurrent()) return@requestFailure null
            pending = restore(session)
            if (pending && wasPending) {
                if (!isCurrent()) return@requestFailure null
                gateway.retryPendingDeletions(session)
                if (!isCurrent()) return@requestFailure null
                pending = restore(session)
            }
            if (pending || !isCurrent()) return@requestFailure null
            onCatalogueReady()
            val outcome = gateway.syncServerDownloads(session)
            pending = gateway.pendingPurge(session)
            when (outcome) {
                is OfflineSyncOutcome.Success -> null
                is OfflineSyncOutcome.Failure -> outcome.failure
            }
        }
        return RefreshResult(pending, failure)
    }

    private suspend fun restore(session: Session): Boolean =
        gateway.restoreLocalCatalogue(session).pendingPurge || gateway.pendingPurge(session)

    suspend fun cancel(
        session: Session,
        item: DownloadItemUi,
        action: DownloadCancelAction
    ): OfflineDownloadFailure? = requestFailure {
        when (action) {
            DownloadCancelAction.ServerPreparation ->
                gateway.cancelDownload(session, item.itemId, item.downloadId)
            DownloadCancelAction.LocalTransfer ->
                gateway.cancelLocalDownload(session, item.itemId, item.downloadId)
        }.failureOrNull()
    }

    suspend fun retry(
        session: Session,
        item: DownloadItemUi,
        action: DownloadRetryAction
    ): OfflineDownloadFailure? = requestFailure {
        when (action) {
            DownloadRetryAction.ServerPreparation ->
                gateway.retryDownload(session, item.itemId, item.downloadId)
            DownloadRetryAction.LocalTransfer ->
                gateway.retryLocalDownload(session, item.itemId, item.downloadId)
        }.failureOrNull()
    }

    suspend fun delete(
        session: Session,
        itemId: String,
        downloadId: String?
    ): OfflineDownloadFailure? = requestFailure {
        when (val outcome = gateway.deleteDownload(session, itemId, downloadId)) {
            is OfflineDeleteDownloadOutcome.Success -> null
            is OfflineDeleteDownloadOutcome.Failure -> outcome.failure
        }
    }

    private fun OfflineDownloadActionOutcome.failureOrNull(): OfflineDownloadFailure? =
        when (this) {
            is OfflineDownloadActionOutcome.Success -> null
            is OfflineDownloadActionOutcome.Failure -> failure
        }

    private inline fun requestFailure(
        block: () -> OfflineDownloadFailure?
    ): OfflineDownloadFailure? = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        OfflineDownloadFailure.Api(error)
    } catch (_: Exception) {
        OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
    }

    suspend fun localPlaybackError(session: Session, row: OfflineDownloadEntity): Int? {
        val error = try {
            val copy = gateway.localCopy(session, row.itemId)
            // Writer validation can reject an expired copy before returning its metadata.
            val now = clock.nowMillis()
            when {
                row.isExpired(now) || copy?.expiresAt?.let { it <= now } == true ->
                    R.string.downloads_errorExpired
                copy == null ||
                    !copy.file.isFile ||
                    (copy.sizeBytes > 0L && copy.file.length() != copy.sizeBytes) ->
                    R.string.downloads_errorLocalMissing
                else -> return null
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            if (row.isExpired(clock.nowMillis())) {
                R.string.downloads_errorExpired
            } else {
                R.string.downloads_errorLocalMissing
            }
        }
        try {
            gateway.restoreLocalCatalogue(session)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The explicit local-unavailable message takes precedence.
        }
        return error
    }
}

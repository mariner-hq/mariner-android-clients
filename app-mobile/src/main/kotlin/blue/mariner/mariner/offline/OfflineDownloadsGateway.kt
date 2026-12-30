package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import kotlinx.coroutines.flow.Flow

/** App-facing download operations over core:api, the offline repository and the work queue. */
interface OfflineDownloadsGateway {
    suspend fun syncServerDownloads(session: Session): OfflineSyncOutcome

    suspend fun downloadOptions(session: Session, itemId: String): OfflineDownloadOptionsOutcome

    suspend fun requestDownload(
        session: Session,
        itemId: String,
        request: DownloadRequest = DownloadRequest()
    ): OfflineRequestDownloadOutcome

    suspend fun requestOriginal(
        session: Session,
        itemId: String,
        title: String
    ): OfflineRequestDownloadOutcome = OfflineRequestDownloadOutcome.Failure(
        OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE)
    )

    /** Cancels a server preparation record (queued, waiting or preparing). */
    suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome

    /** Retries a failed or cancelled server preparation record. */
    suspend fun retryDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome

    /**
     * Re-enqueues a local transfer for a server READY copy without calling
     * server preparation retry. Suppressed local cancellations are cleared.
     */
    suspend fun retryLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome

    /**
     * Cancels local transfer work and suppresses automatic re-enqueue until
     * an explicit retry or new download action. A committed READY local copy
     * is never deleted by this action.
     */
    suspend fun cancelLocalDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome

    suspend fun deleteDownload(
        session: Session,
        itemId: String,
        downloadId: String? = null
    ): OfflineDeleteDownloadOutcome

    suspend fun localCopy(session: Session, itemId: String): OfflineLocalCopy?

    suspend fun localResume(session: Session, itemId: String): OfflineLocalPlaybackState?

    suspend fun saveLocalResume(
        session: Session,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double? = null,
        completed: Boolean = false,
        writer: blue.mariner.mariner.core.offline.OfflinePlaybackWriter? = null
    ): Boolean

    suspend fun clearLocalResume(session: Session, itemId: String): Boolean

    suspend fun pendingPurge(session: Session): Boolean

    fun observePendingPurge(session: Session): Flow<Boolean>

    fun observeDownloads(session: Session): Flow<List<OfflineDownloadEntity>>

    suspend fun restoreLocalCatalogue(session: Session): OfflineRestoreResult

    suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary

    suspend fun signOutPurge(session: Session): OfflinePurgeOutcome
}

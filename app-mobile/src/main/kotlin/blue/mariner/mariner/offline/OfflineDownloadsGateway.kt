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

    suspend fun cancelDownload(
        session: Session,
        itemId: String,
        downloadId: String
    ): OfflineDownloadActionOutcome

    suspend fun retryDownload(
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

    fun observeDownloads(session: Session): Flow<List<OfflineDownloadEntity>>

    suspend fun restoreLocalCatalogue(session: Session): OfflineRestoreResult

    suspend fun retryPendingDeletions(session: Session): OfflineRetrySummary

    suspend fun signOutPurge(session: Session): OfflinePurgeOutcome
}

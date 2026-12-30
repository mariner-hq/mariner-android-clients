package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadFileTransport
import blue.mariner.mariner.core.offline.DownloadSessionOwnership
import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.DownloadWorkRuntime
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.session.SessionGateway

/** Verifies that the active session still owns the requested server/account. */
class SessionDownloadOwnership(private val sessionGateway: SessionGateway) :
    DownloadSessionOwnership {
    override suspend fun isActive(serverKey: String, accountId: String): Boolean =
        OfflineAccountIdentity.matches(
            sessionGateway.session.value,
            serverKey,
            accountId
        )
}

/** Runtime dependencies consumed by OfflineDownloadWorker through the registry. */
class AppDownloadWorkRuntime(
    override val repository: OfflineDownloadRepository,
    override val transport: DownloadFileTransport,
    override val sessionOwnership: DownloadSessionOwnership,
    private val playbackWork: OfflinePlaybackWork
) : DownloadWorkRuntime {
    override fun onCopyReady(request: DownloadWorkRequest) {
        playbackWork.enqueue(
            OfflineAccountKey(request.serverKey, request.accountId),
            refresh = true,
            itemId = request.itemId
        )
    }
}

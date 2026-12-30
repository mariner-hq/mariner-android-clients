package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineRemoteDownloadCleaner
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext

/**
 * Best-effort server cleanup for explicit user-initiated deleteDownload calls.
 * Sign-out and expiry purges are local-only per ADR-010 and never use this
 * cleaner. Only the account that owns the active session may touch server
 * records so a stale marker can never delete another account's downloads.
 */
class SessionRemoteDownloadCleaner(private val sessionGateway: SessionGateway) :
    OfflineRemoteDownloadCleaner {
    override suspend fun cleanup(
        serverKey: String,
        accountId: String,
        downloads: List<OfflineDownloadEntity>
    ): Boolean {
        if (downloads.isEmpty()) return true
        val fence = sessionGateway.downloadFence(OfflineAccountKey(serverKey, accountId))
            ?: return false
        val owner = currentCoroutineContext()[DownloadCleanupOwner]
        if (owner != null && owner.fence != fence) return false
        val client = sessionGateway.downloadClient(fence) ?: return false
        var allSucceeded = true
        for (download in downloads) {
            val downloadId = download.downloadId
            if (download.isOriginal || downloadId.isBlank()) continue
            if (sessionGateway.currentSignOutFence() != fence) return false
            try {
                client.deleteDownload(downloadId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) {
                    sessionGateway.expireIfCurrent(fence)
                    return false
                }
                if (!isAlreadyGone(error)) {
                    allSucceeded = false
                }
            }
        }
        return allSucceeded
    }

    private fun isAlreadyGone(error: MarinerError): Boolean =
        error is MarinerError.Server && error.statusCode in ALREADY_GONE_STATUSES

    private companion object {
        val ALREADY_GONE_STATUSES = setOf(404, 410)
    }
}

package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineRemoteDownloadCleaner
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException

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
        val active = sessionGateway.session.value ?: return false
        if (!OfflineAccountIdentity.matches(active, serverKey, accountId)) return false
        val client = sessionGateway.authenticatedClient() ?: return false
        var allSucceeded = true
        for (download in downloads) {
            val downloadId = download.downloadId
            if (downloadId.isBlank()) continue
            try {
                client.deleteDownload(downloadId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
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

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The store clears in-memory session state before surfacing this error.
        }
    }

    private companion object {
        val ALREADY_GONE_STATUSES = setOf(404, 410)
    }
}

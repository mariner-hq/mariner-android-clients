package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.offline.OfflineAccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException

/** Production discovery gateway wrapping the live authenticated API client. */
class SessionDiscoveryGateway(
    private val sessionGateway: SessionGateway,
    private val downloads: OfflineDownloadRepository? = null
) : DiscoveryGateway {
    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries =
        authenticatedClient().browse(request)

    override suspend fun item(id: String): ItemDetail = authenticatedClient().item(id)

    override suspend fun watchedSnapshot(id: String): PlaybackSyncResponse? =
        authenticatedClient().playbackSync(id, launch = false)

    override suspend fun changeWatched(
        id: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse = authenticatedClient().updatePlaybackSync(id, request)

    override suspend fun localPlayAction(id: String): DetailPlayAction? {
        val session = sessionGateway.session.value ?: return null
        val key = OfflineAccountIdentity.from(session) ?: return null
        // Read a verified local copy without opening a playback writer or changing the outbox.
        val copy = try {
            downloads?.lookupLocalCopy(key.serverKey, key.accountId, id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RuntimeException) {
            // The player also falls back to streaming when the local index is unavailable.
            throw MarinerError.Decoding(error)
        } ?: return null
        if (copy.sizeBytes <= 0L) return null
        if (copy.expiresAt?.let { it <= System.currentTimeMillis() } == true) return null
        return playAction(copy.resume?.completed, copy.resume?.positionSeconds)
    }

    override suspend fun show(id: String): ShowDetail = authenticatedClient().show(id)

    override suspend fun season(id: String): SeasonDetail = authenticatedClient().season(id)

    override suspend fun seasonItems(id: String, offset: Int?, limit: Int?): PaginatedMediaItems =
        authenticatedClient().seasonItems(id, offset, limit)

    override suspend fun search(
        query: String,
        type: String?,
        offset: Int?,
        limit: Int?
    ): SearchResponse = authenticatedClient().search(query, type, offset, limit)

    private fun authenticatedClient(): MarinerApiClient =
        sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()
}

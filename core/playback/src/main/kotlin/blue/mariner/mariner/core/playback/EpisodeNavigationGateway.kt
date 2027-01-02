package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSnapshotsResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail

/** Bound to the authenticated client captured when this playback session started. */
interface EpisodeNavigationGateway {
    suspend fun item(id: String): ItemDetail
    suspend fun previousEpisode(id: String): ItemDetail?
    suspend fun nextUp(id: String): ItemDetail?
    suspend fun season(id: String): SeasonDetail
    suspend fun show(id: String): ShowDetail
    suspend fun seasonItems(id: String, offset: Int, limit: Int): PaginatedMediaItems
    val viewerId: String?
    suspend fun playbackSnapshots(ids: List<String>): PlaybackSnapshotsResponse
}

class ApiEpisodeNavigationGateway(
    private val client: MarinerApiClient,
    override val viewerId: String? = null
) : EpisodeNavigationGateway {
    override suspend fun item(id: String) = client.item(id)
    override suspend fun previousEpisode(id: String) = client.previousEpisode(id)
    override suspend fun nextUp(id: String) = client.nextUp(id)
    override suspend fun season(id: String) = client.season(id)
    override suspend fun show(id: String) = client.show(id)
    override suspend fun seasonItems(id: String, offset: Int, limit: Int) =
        client.seasonItems(id, offset, limit, presentableOnly = true)

    override suspend fun playbackSnapshots(ids: List<String>) = try {
        client.playbackSnapshots(ids)
    } catch (error: IllegalArgumentException) {
        // The batch contract requires UUIDs; malformed catalog IDs must not crash the player.
        throw MarinerError.Decoding(error)
    }
}

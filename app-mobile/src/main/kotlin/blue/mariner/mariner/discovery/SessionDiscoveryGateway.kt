package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.session.SessionGateway

/** Production discovery gateway wrapping the live authenticated API client. */
class SessionDiscoveryGateway(private val sessionGateway: SessionGateway) : DiscoveryGateway {
    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries =
        authenticatedClient().browse(request)

    override suspend fun item(id: String): ItemDetail = authenticatedClient().item(id)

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

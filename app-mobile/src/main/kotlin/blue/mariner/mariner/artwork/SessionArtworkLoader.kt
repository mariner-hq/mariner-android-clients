package blue.mariner.mariner.artwork

import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.design.ArtworkSessionBinding
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope

fun interface SessionArtworkFetcher {
    suspend fun fetch(
        client: MarinerApiClient,
        pathOrUrl: String,
        maxBytes: Long
    ): ArtworkFetchResult
}

class SessionArtworkLoader(
    sessionGateway: SessionGateway,
    loader: MarinerImageLoader = MarinerImageLoader.Shared,
    scope: CoroutineScope,
    clientFetcher: SessionArtworkFetcher = SessionArtworkFetcher { client, path, limit ->
        client.fetchArtwork(path, limit)
    }
) {
    private val binding = ArtworkSessionBinding(
        loader = loader,
        scope = scope,
        owners = sessionGateway.signOutFence,
        currentOwner = sessionGateway::currentSignOutFence,
        namespace = { "${it.serverUrl}|${it.userId}" }
    ) { owner, path, limit ->
        val client = sessionGateway.authenticatedClient()
        if (client == null || sessionGateway.currentSignOutFence() != owner) {
            ArtworkFetchResult.Unauthorized
        } else {
            clientFetcher.fetch(client, path, limit)
        }
    }

    fun start() = binding.start()

    internal suspend fun fetchFor(owner: SessionSignOutFence, path: String, limit: Long) =
        binding.fetchFor(owner, path, limit)
}

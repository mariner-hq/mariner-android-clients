package blue.mariner.mariner.tv.artwork

import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerImageFetcher
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Indirection over the typed `core:api` artwork call so tests can use fakes. */
fun interface TvArtworkFetcher {
    suspend fun fetch(
        client: MarinerApiClient,
        pathOrUrl: String,
        maxBytes: Long
    ): ArtworkFetchResult
}

private object ScopedTvArtworkFetcher : TvArtworkFetcher {
    override suspend fun fetch(
        client: MarinerApiClient,
        pathOrUrl: String,
        maxBytes: Long
    ): ArtworkFetchResult = client.fetchArtwork(pathOrUrl, maxBytes)
}

/**
 * Configures the shared bounded image loader for the active TV session.
 *
 * The namespace is server + user fenced, so a sign-out or account switch
 * synchronously clears decoded cache entries, cancels queued/running loads and
 * releases old waiters. The fetcher always calls `fetchArtwork` through the
 * live authenticated `core:api` client and re-checks the fenced account before
 * and after the request. Unauthorized artwork results degrade to the placeholder
 * (no token leak, no UI protocol error) while normal API calls retain
 * session-expiry handling.
 */
class TvArtworkLoader(
    private val sessionGateway: SessionGateway,
    private val loader: MarinerImageLoader = MarinerImageLoader.Shared,
    private val scope: CoroutineScope,
    private val clientFetcher: TvArtworkFetcher = ScopedTvArtworkFetcher
) {
    private val lock = Any()

    @Volatile
    private var activeAccount: TvAccountIdentity? = null
    private var configured = false
    private var started = false

    fun start() {
        synchronized(lock) {
            if (started) return
            started = true
        }
        scope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
    }

    internal fun onSessionChanged(session: Session?) {
        val account = session?.let(TvAccountIdentity::from)
        if (account == activeAccount && configured) return
        activeAccount = account
        configured = true
        if (account == null) {
            loader.setFetcher(null)
            loader.setNamespace(null)
            return
        }
        val namespace = "${account.serverUrl}|${account.userId}"
        val fetcher = MarinerImageFetcher { path, maxBytes ->
            fetchFor(account, path, maxBytes)
        }
        loader.configure(namespace, fetcher)
    }

    internal suspend fun fetchFor(
        account: TvAccountIdentity,
        pathOrUrl: String,
        maxBytes: Long
    ): ArtworkFetchResult {
        if (currentAccount() != account) return ArtworkFetchResult.Unauthorized
        val client = sessionGateway.authenticatedClient()
            ?: return ArtworkFetchResult.Unauthorized
        return try {
            val result = clientFetcher.fetch(client, pathOrUrl, maxBytes)
            if (currentAccount() != account) {
                ArtworkFetchResult.Unauthorized
            } else {
                result
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            ArtworkFetchResult.Failed(MarinerError.Network(error))
        }
    }

    private fun currentAccount(): TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
}

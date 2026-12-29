package blue.mariner.mariner.core.design

import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** A new login can reuse the same namespace without an observable sign-out in between. */
class ArtworkSessionBinding<Owner : Any>(
    private val loader: MarinerImageLoader,
    private val scope: CoroutineScope,
    private val owners: Flow<Owner?>,
    private val currentOwner: () -> Owner?,
    private val namespace: (Owner) -> String,
    private val fetch: suspend (Owner, String, Long) -> ArtworkFetchResult
) {
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch {
            owners.distinctUntilChanged().collect { owner ->
                if (owner == null) {
                    loader.configure(null, null)
                } else {
                    val fetcher = MarinerImageFetcher { path, limit ->
                        fetchFor(owner, path, limit)
                    }
                    loader.configure(namespace(owner), fetcher, replaceSession = true)
                }
            }
        }
    }

    suspend fun fetchFor(owner: Owner, path: String, maxBytes: Long): ArtworkFetchResult {
        if (currentOwner() != owner) return ArtworkFetchResult.Unauthorized
        val result = try {
            fetch(owner, path, maxBytes)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            ArtworkFetchResult.Failed(MarinerError.Network(error))
        }
        return if (currentOwner() == owner) result else ArtworkFetchResult.Unauthorized
    }
}

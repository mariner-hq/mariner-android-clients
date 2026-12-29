package blue.mariner.mariner.collections

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/** One replaceable page read and independent writes for the active collection route. */
internal class CollectionRequests(
    owner: CoroutineScope,
    session: SessionGateway,
    onSessionChanged: () -> Unit
) {
    private val requests = DiscoveryBreadthRequests(owner, session, onSessionChanged)
    private var read: Job? = null

    fun cancelAll() {
        requests.cancelAll()
        read = null
    }

    fun cancelRead() {
        read?.cancel()
        read = null
    }

    suspend fun ensureCurrent() = requests.ensureCurrent()

    fun <T> read(request: suspend () -> T, success: (T) -> Unit, failure: (MarinerError) -> Unit) {
        cancelRead()
        read = launch(request, success, failure)
    }

    fun <T> launch(
        request: suspend () -> T,
        success: (T) -> Unit,
        failure: (MarinerError) -> Unit
    ): Job = requests.launch { isCurrent ->
        val result = try {
            request()
        } catch (error: MarinerError) {
            if (!isCurrent()) return@launch
            failure(error)
            if (error is MarinerError.Unauthorized && isCurrent()) requests.unauthorized()
            return@launch
        }
        if (isCurrent()) success(result)
    }
}

internal fun List<CollectionUi>.upsert(row: CollectionUi): List<CollectionUi> =
    if (any { it.id == row.id }) map { if (it.id == row.id) row else it } else this + row

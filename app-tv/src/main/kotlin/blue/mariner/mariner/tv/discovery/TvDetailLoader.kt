package blue.mariner.mariner.tv.discovery

import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One active request per detail route. Replacing the title, account or page cancels its predecessor. */
internal class TvDetailLoader<S : Any>(
    scope: CoroutineScope,
    session: SessionGateway,
    private val messages: TvErrorMessages,
    private val loading: S,
    private val error: (String) -> S,
    private val fetch: suspend (String) -> S?,
    private val onLoaded: () -> Unit = {}
) {
    private val state = MutableStateFlow(loading)
    val uiState = state.asStateFlow()
    val subscriptionCount = state.subscriptionCount

    fun publishIfCurrent(expected: S, next: S) {
        if (state.value === expected) state.value = next
    }

    private var currentId: String? = null
    private val request = TvDiscoveryRequests(scope, session, messages) {
        currentId = null
        state.value = loading
    }.slot()

    fun load(id: String, failed: Boolean) {
        if (id == currentId && !failed) return
        currentId = id
        retry()
    }

    fun retry() {
        val id = currentId ?: return
        if (!TvServerIds.isValid(id)) {
            request.cancel()
            state.value = error(messages.unexpectedMessage())
            return
        }
        replace(loading, error, fetch, onLoaded)
    }

    fun replace(
        pending: S,
        failure: (String) -> S,
        fetch: suspend (String) -> S?,
        afterLoad: () -> Unit = {}
    ) {
        val id = currentId ?: return
        state.value = pending
        request.replace(
            fetch = { fetch(id) },
            failure = { state.value = failure(it) },
            success = { result ->
                state.value = result
                if (state.value === result) afterLoad()
            }
        )
    }
}

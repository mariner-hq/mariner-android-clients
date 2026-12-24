package blue.mariner.mariner.tv.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** One active request per detail route. Replacing the title, account or page cancels its predecessor. */
internal class TvDetailLoader<S : Any>(
    private val scope: CoroutineScope,
    private val session: SessionGateway,
    private val messages: TvErrorMessages,
    private val loading: S,
    private val error: (String) -> S,
    private val fetch: suspend (String) -> S?,
    private val onLoaded: () -> Unit = {}
) {
    private val state = MutableStateFlow(loading)
    val uiState = state.asStateFlow()
    private var currentId: String? = null
    private var request: Job? = null
    private var account = activeAccount()

    init {
        scope.launch {
            session.session.collect { value ->
                val next = value?.let(TvAccountIdentity::from)
                if (account != next) {
                    account = next
                    request?.cancel()
                    request = null
                    currentId = null
                    state.value = loading
                }
            }
        }
    }

    private fun activeAccount() = session.session.value?.let(TvAccountIdentity::from)

    fun load(id: String, retry: Boolean) {
        if (id == currentId && !retry) return
        currentId = id
        retry()
    }

    fun retry() {
        val id = currentId ?: return
        if (!TvServerIds.isValid(id)) {
            request?.cancel()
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
        request?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            state.value = pending
            if (!isActive || account != activeAccount()) return@launch
            val result = try {
                fetch(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: MarinerError) {
                if (!isActive || account != activeAccount()) return@launch
                if (cause is MarinerError.Unauthorized) {
                    state.value = loading
                    try {
                        session.handleUnauthorized()
                    } catch (_: SessionStorageException) {
                        // The session gateway has already exposed the expiry notice.
                    }
                } else {
                    state.value = failure(messages.sessionMessage(cause))
                }
                return@launch
            } catch (_: RuntimeException) {
                null
            }
            if (!isActive || account != activeAccount()) return@launch
            state.value = result ?: failure(messages.unexpectedMessage())
            if (result != null && isActive) {
                request = null
                afterLoad()
            }
        }
        request = job
        job.start()
    }
}

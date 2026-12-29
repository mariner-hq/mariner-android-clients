package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Replacing the detail cancels all its work. Sibling actions replace only their own job. */
internal class DetailRequests<S>(
    private val scope: CoroutineScope,
    private val session: SessionGateway,
    private val initial: S,
    private val isError: (S) -> Boolean
) {
    enum class Action { Load, Episodes, Favorite, Party }

    val state = MutableStateFlow(initial)
    val uiState = state.asStateFlow()
    private val jobs = mutableMapOf<Action, Job>()
    private var owner = session.currentSignOutFence()
    private var id: String? = null
    val currentId: String?
        get() = id?.takeIf { owner != null && owner == session.currentSignOutFence() }

    init {
        scope.launch {
            session.signOutFence.collect { syncOwner() }
        }
    }

    // A route can load before the session collector receives the new generation.
    private fun syncOwner() {
        val active = session.currentSignOutFence()
        if (owner == active) return
        owner = active
        replace(null)
        state.value = initial
    }

    private fun replace(next: String?) {
        id = next
        val previous = jobs.values.toList()
        jobs.clear()
        previous.forEach { it.cancel() }
    }

    fun <T> load(
        id: String,
        force: Boolean,
        fetch: suspend (String) -> T,
        failure: (MarinerError) -> S,
        success: suspend CoroutineScope.(T) -> Unit
    ) {
        syncOwner()
        if (owner == null) return
        if (!force && id == currentId && !isError(state.value)) return
        replace(id)
        request(Action.Load, { initial }, fetch, { state.value = failure(it) }, success)
    }

    fun <T> request(
        action: Action,
        start: (S) -> S,
        fetch: suspend (String) -> T,
        failure: (MarinerError) -> Unit,
        success: suspend CoroutineScope.(T) -> Unit
    ) {
        val target = currentId ?: return
        val fence = owner ?: return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            fun current() = isActive && currentId == target
            if (!current()) return@launch
            val result = try {
                fetch(target)
            } catch (error: MarinerError) {
                if (!current()) return@launch
                if (error is MarinerError.Unauthorized) {
                    try {
                        session.handleUnauthorized(fence)
                    } catch (_: SessionStorageException) {
                        // The session gateway has already exposed the expiry notice.
                    }
                    if (current()) state.value = initial
                } else {
                    failure(error)
                }
                return@launch
            }
            if (current()) success(result)
        }
        // A synchronous state observer can retry or navigate during publication.
        jobs.put(action, job)?.cancel()
        state.value = start(state.value)
        job.start()
    }
}

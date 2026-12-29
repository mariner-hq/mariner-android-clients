package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/** Main-thread lifetime for a discovery screen. Route changes cancel only the request children. */
internal class DiscoveryBreadthRequests(
    private val owner: CoroutineScope,
    private val session: SessionGateway,
    private val onSessionChanged: () -> Unit
) {
    private val requests = owner + SupervisorJob(owner.coroutineContext.job)
    private var binding = currentBinding()
    private var unauthorizedHandled = false

    init {
        owner.launch { session.session.collect { syncSession() } }
        owner.launch { session.signOutFence.collect { syncSession() } }
    }

    fun cancelAll() = requests.coroutineContext.cancelChildren()

    /** Check the live fence even before the observer runs, including after non-cooperative calls. */
    fun launch(block: suspend (isCurrent: () -> Boolean) -> Unit): Job {
        val expected = binding
        return requests.launch {
            val isCurrent = { isActive && expected == currentBinding() }
            if (isCurrent()) block(isCurrent)
        }
    }

    /** A multi-step request must still own its session before issuing the next call. */
    suspend fun ensureCurrent() {
        if (!currentCoroutineContext().isActive || binding != currentBinding()) {
            throw CancellationException("Discovery request superseded")
        }
    }

    fun unauthorized() {
        val expired = binding
        val fence = expired.fence ?: return
        if (unauthorizedHandled || expired != currentBinding()) return
        unauthorizedHandled = true
        // Expiry can clear the session and cancel the request that reported it.
        owner.launch {
            if (expired != binding || expired != currentBinding()) return@launch
            try {
                session.handleUnauthorized(fence)
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    private fun syncSession() {
        val next = currentBinding()
        if (next == binding) return
        binding = next
        cancelAll()
        unauthorizedHandled = false
        onSessionChanged()
    }

    private fun currentBinding() = Binding(
        session.session.value?.let(AccountIdentity::from),
        session.currentSignOutFence()
    )

    private data class Binding(val account: AccountIdentity?, val fence: SessionSignOutFence?)
}

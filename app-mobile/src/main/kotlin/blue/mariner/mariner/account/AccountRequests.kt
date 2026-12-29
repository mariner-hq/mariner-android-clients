package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Main-thread request lifetime shared by independent Account sections. */
internal class AccountRequests(
    private val parent: CoroutineScope,
    private val sessions: SessionGateway
) {
    private val lifetime = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + lifetime)
    private var account: AccountIdentity? = null
    private var fence: SessionSignOutFence? = null
    private var expired = false

    val hasAccount: Boolean
        get() = account != null

    val isCurrent: Boolean
        get() = hasAccount &&
            account == sessions.session.value?.let(AccountIdentity::from) &&
            fence == sessions.currentSignOutFence()

    fun bind(identity: AccountIdentity?, generation: SessionSignOutFence?): Boolean {
        if (account == identity && fence == generation) return false
        lifetime.cancelChildren()
        account = identity
        fence = generation
        expired = false
        return true
    }

    // Check both sides of suspension: a queued write must never start on a new account,
    // and a non-cooperative response must not publish after cancellation.
    fun <T> submit(
        request: suspend () -> T,
        failure: (MarinerError?) -> Unit,
        finished: () -> Unit = {},
        success: suspend (T) -> Unit
    ): Job = scope.launch {
        if (!isCurrent) return@launch
        try {
            val result = request()
            if (isActive && isCurrent) success(result)
        } catch (error: MarinerError) {
            if (!isActive || !isCurrent) return@launch
            if (error is MarinerError.Unauthorized) {
                failure(null)
                expire()
            } else {
                failure(error)
            }
        } finally {
            if (isActive && isCurrent) finished()
        }
    }

    private fun expire() {
        if (expired) return
        expired = true
        val expected = fence
        // Clearing the session cancels its requests, not the clear itself.
        parent.launch {
            if (!isCurrent || fence != expected) return@launch
            try {
                sessions.handleUnauthorized()
            } catch (_: SessionStorageException) {
                // The gateway already exposed the expiry notice.
            }
        }
    }
}

package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionExpiryDispatcher
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Main-thread request lifetime shared by independent Account sections. */
internal class AccountRequests(parent: CoroutineScope, private val sessions: SessionGateway) {
    private val lifetime = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + lifetime)
    private var account: AccountIdentity? = null
    private var fence: SessionSignOutFence? = null
    private val expiry = SessionExpiryDispatcher(sessions, parent)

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
        expiry.reset()
        return true
    }

    // Check both sides of suspension: a queued write must never start on a new account,
    // and a non-cooperative response must not publish after cancellation.
    fun <T> submit(
        request: suspend () -> T,
        failure: (MarinerError?) -> Unit,
        finished: () -> Unit = {},
        success: suspend (T) -> Unit
    ): Job {
        val expected = fence
        return scope.launch {
            if (expected == null || expected != fence || !isCurrent) return@launch
            try {
                val result = request()
                if (isActive && isCurrent) success(result)
            } catch (error: MarinerError) {
                if (!isActive || !isCurrent) return@launch
                if (error is MarinerError.Unauthorized) {
                    failure(null)
                    expiry.expire(expected) { isCurrent && fence == expected }
                } else {
                    failure(error)
                }
            } finally {
                if (isActive && isCurrent) finished()
            }
        }
    }
}

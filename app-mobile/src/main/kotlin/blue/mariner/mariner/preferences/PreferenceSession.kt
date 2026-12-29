package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionExpiryDispatcher
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Nonsecret owner of a signed-in preference request, including same-user sign-ins. */
internal data class PreferenceOwner(val account: AccountIdentity, val fence: SessionSignOutFence)

internal class PreferenceSession(
    private val gateway: SessionGateway,
    private val scope: CoroutineScope
) {
    private var observed = current()
    private val expiry = SessionExpiryDispatcher(gateway, scope)

    val owner: PreferenceOwner?
        get() = observed?.takeIf(::isCurrent)

    fun observe(onChange: () -> Unit) {
        fun sync() {
            val next = current()
            if (next == observed) return
            observed = next
            expiry.reset()
            onChange()
        }
        scope.launch { gateway.session.collect { sync() } }
        scope.launch { gateway.signOutFence.collect { sync() } }
    }

    // Reject a previous binding even if sign-out and restoration produced equal account fields.
    fun isCurrent(expected: PreferenceOwner): Boolean =
        observed === expected && expected == current()

    fun expire(expected: PreferenceOwner) {
        expiry.expire(expected.fence) { isCurrent(expected) }
    }

    private fun current(): PreferenceOwner? {
        val session = gateway.session.value ?: return null
        val fence = gateway.currentSignOutFence() ?: return null
        if (session.userId != fence.userId || session.serverUrl != fence.serverUrl) return null
        return PreferenceOwner(AccountIdentity.from(session), fence)
    }
}

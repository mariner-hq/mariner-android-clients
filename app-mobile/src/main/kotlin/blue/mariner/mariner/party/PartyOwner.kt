package blue.mariner.mariner.party

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** A room belongs to one sign-in, even when the next login has identical account fields. */
internal data class PartyOwner(val account: AccountIdentity, val fence: SessionSignOutFence)

internal fun SessionGateway.partyOwner(): PartyOwner? {
    val fence = currentSignOutFence() ?: return null
    val active = session.value ?: return null
    if (fence.serverUrl != active.serverUrl || fence.userId != active.userId) return null
    return PartyOwner(AccountIdentity.from(active), fence)
}

internal fun SessionGateway.observePartyOwner(
    scope: CoroutineScope,
    changed: (PartyOwner?) -> Unit
) {
    scope.launch {
        // Read live values: either notification may already have been superseded.
        combine(session, signOutFence) { _, _ -> Unit }.collect { changed(partyOwner()) }
    }
}

internal suspend fun SessionGateway.expirePartyOwner(owner: PartyOwner) {
    if (owner != partyOwner()) return
    try {
        handleUnauthorized(owner.fence)
    } catch (_: SessionStorageException) {
        // The session gateway has already exposed the expiry notice.
    }
}

package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Application/session-scoped best-effort leave runner.
 *
 * Leaving must survive destination navigation popping the screen and clearing
 * its ViewModelStore, so the HTTP leave runs in a long-lived scope that is
 * independent of any ViewModel. Account fencing and the server idempotency of
 * `POST /leave` keep a late call harmless.
 */
class PartyLeaveDispatcher(
    private val partyGateway: PartyGateway,
    private val sessionGateway: SessionGateway,
    private val scope: CoroutineScope
) {
    fun leave(partyId: String, onFinished: () -> Unit = {}) {
        if (partyId.isBlank()) {
            onFinished()
            return
        }
        scope.launch {
            try {
                partyGateway.leaveParty(partyId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) {
                    try {
                        sessionGateway.handleUnauthorized()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: SessionStorageException) {
                        // The session gateway has already exposed the expiry notice.
                    }
                }
            } finally {
                onFinished()
            }
        }
    }
}

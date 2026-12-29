package blue.mariner.mariner.realtime

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.party.PartySleeper
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Shell-scoped owner for the viewer event stream. It starts only while the
 * signed-in discovery shell is in the foreground, stops on background,
 * sign-out or account switch, and keeps all work fenced to the active session.
 */
@HiltViewModel
class ViewerEventsShellViewModel @Inject constructor(
    sessionGateway: SessionGateway,
    partyGateway: PartyGateway,
    invalidations: ViewerInvalidationBus,
    sleeper: PartySleeper
) : ViewModel() {
    private val coordinator = ViewerEventCoordinator(
        sessionGateway = sessionGateway,
        partyGateway = partyGateway,
        invalidations = invalidations,
        scope = viewModelScope,
        sleep = { millis -> sleeper.sleep(millis) }
    )

    init {
        viewModelScope.launch {
            sessionGateway.signOutFence.collect {
                coordinator.onSessionChanged(sessionGateway.session.value)
            }
        }
    }

    fun onForeground() {
        coordinator.onForeground()
    }

    fun onBackground() {
        coordinator.onBackground()
    }

    override fun onCleared() {
        coordinator.close()
    }
}

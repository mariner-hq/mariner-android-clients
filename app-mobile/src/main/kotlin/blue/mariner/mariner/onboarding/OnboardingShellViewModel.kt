package blue.mariner.mariner.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.preferences.PreferenceSession
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Immutable onboarding shell state; no tour is shown until preferences settle. */
data class OnboardingUiState(
    val loaded: Boolean = false,
    val autoShowTour: Boolean = false,
    val manualTour: Boolean = false,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false
) {
    val showTour: Boolean
        get() = (loaded && autoShowTour) || manualTour
}

/**
 * Shell-scoped owner for first-run tour preferences. Loading is account-fenced
 * and only runs while signed in and in the foreground. A failed preference
 * read skips the automatic tour without blocking Home; completion closes only
 * after the server confirms the write, and manual replay never writes.
 */
@HiltViewModel
class OnboardingShellViewModel @Inject constructor(
    sessionGateway: SessionGateway,
    private val accountGateway: AccountGateway
) : ViewModel() {
    private val mutableState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

    private val session = PreferenceSession(sessionGateway, viewModelScope)
    private var foreground = false
    private var readSucceeded = false
    private var loadJob: Job? = null
    private var saveJob: Job? = null

    init {
        session.observe {
            loadJob?.cancel()
            saveJob?.cancel()
            loadJob = null
            saveJob = null
            readSucceeded = false
            mutableState.value = OnboardingUiState()
            loadIfNeeded()
        }
    }

    fun onForeground() {
        foreground = true
        loadIfNeeded()
    }

    fun onBackground() {
        foreground = false
    }

    /** Opens the manual tour without reading or writing any preference. */
    fun replayTour() {
        mutableState.update {
            it.copy(manualTour = true, saveFailed = false)
        }
    }

    /** Completes the first-run tour or closes a manual replay locally. */
    fun completeTour() {
        val state = mutableState.value
        if (state.isSaving) return
        if (state.manualTour) {
            mutableState.update {
                it.copy(manualTour = false, saveFailed = false)
            }
            return
        }
        if (!state.loaded || !state.autoShowTour) return
        val owner = session.owner ?: return
        mutableState.update { it.copy(isSaving = true, saveFailed = false) }
        saveJob = viewModelScope.launch {
            if (!session.isCurrent(owner)) return@launch
            try {
                val applied = accountGateway.setPreference(
                    TOUR_COMPLETED_KEY,
                    JsonPrimitive(true)
                )
                if (!isActive || !session.isCurrent(owner)) return@launch
                if (!applied.applied) {
                    mutableState.update { it.copy(isSaving = false, saveFailed = true) }
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        isSaving = false,
                        saveFailed = false,
                        autoShowTour = false
                    )
                }
            } catch (cancellation: CancellationException) {
                if (session.isCurrent(owner)) {
                    mutableState.update { it.copy(isSaving = false) }
                }
                throw cancellation
            } catch (error: MarinerError) {
                if (!isActive || !session.isCurrent(owner)) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isSaving = false) }
                    session.expire(owner)
                } else {
                    mutableState.update { it.copy(isSaving = false, saveFailed = true) }
                }
            }
        }
    }

    fun retrySave() {
        completeTour()
    }

    private fun loadIfNeeded() {
        if (!foreground || readSucceeded || loadJob?.isActive == true) return
        val owner = session.owner ?: return
        loadJob = viewModelScope.launch {
            if (!session.isCurrent(owner)) return@launch
            try {
                val response = accountGateway.preferences()
                if (!isActive || !session.isCurrent(owner)) return@launch
                readSucceeded = true
                val completed = response.preferences
                    .firstOrNull { it.key == TOUR_COMPLETED_KEY }
                    ?.value
                    ?.let { value -> (value as? JsonPrimitive)?.booleanOrNull }
                    ?: false
                mutableState.update {
                    it.copy(loaded = true, autoShowTour = !completed, saveFailed = false)
                }
            } catch (error: MarinerError) {
                if (!isActive || !session.isCurrent(owner)) return@launch
                mutableState.update { it.copy(loaded = true, autoShowTour = false) }
                if (error is MarinerError.Unauthorized) session.expire(owner)
            }
        }
    }

    private companion object {
        const val TOUR_COMPLETED_KEY = "onboarding.tour_completed"
    }
}

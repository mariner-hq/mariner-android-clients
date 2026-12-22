package blue.mariner.mariner.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    private val sessionGateway: SessionGateway,
    private val accountGateway: AccountGateway
) : ViewModel() {
    private val mutableState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var foreground = false
    private var loadGeneration = 0L
    private var completionGeneration = 0L
    private var loadingAccount: AccountIdentity? = null
    private var loadedAccount: AccountIdentity? = null
    private var unauthorizedRouted = false
    private var loadJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
    }

    fun onForeground() {
        foreground = true
        val session = sessionGateway.session.value ?: return
        val account = AccountIdentity.from(session)
        if (account != loadedAccount && account != loadingAccount) load(account)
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
        val session = sessionGateway.session.value ?: return
        val account = AccountIdentity.from(session)
        val generation = ++completionGeneration
        mutableState.update { it.copy(isSaving = true, saveFailed = false) }
        saveJob = viewModelScope.launch {
            try {
                val applied = accountGateway.setPreference(
                    TOUR_COMPLETED_KEY,
                    JsonPrimitive(true)
                )
                if (!isCurrentCompletion(generation, account)) return@launch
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
                if (isCurrentCompletion(generation, account)) {
                    mutableState.update { it.copy(isSaving = false) }
                }
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentCompletion(generation, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(isSaving = false) }
                    routeUnauthorized(account)
                } else {
                    mutableState.update { it.copy(isSaving = false, saveFailed = true) }
                }
            }
        }
    }

    fun retrySave() {
        completeTour()
    }

    private fun onSessionChanged(session: Session?) {
        val account = session?.let(AccountIdentity::from)
        if (account == observedAccount) return
        observedAccount = account
        resetForAccountChange()
        if (account != null && foreground) load(account)
    }

    private fun resetForAccountChange() {
        loadGeneration += 1L
        completionGeneration += 1L
        loadJob?.cancel()
        saveJob?.cancel()
        loadJob = null
        saveJob = null
        loadingAccount = null
        loadedAccount = null
        unauthorizedRouted = false
        mutableState.value = OnboardingUiState()
    }

    private fun load(account: AccountIdentity) {
        if (!foreground) return
        val generation = ++loadGeneration
        loadingAccount = account
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val response = accountGateway.preferences()
                if (!isCurrentLoad(generation, account)) return@launch
                loadingAccount = null
                loadedAccount = account
                val completed = response.preferences
                    .firstOrNull { it.key == TOUR_COMPLETED_KEY }
                    ?.value
                    ?.let { value -> (value as? JsonPrimitive)?.booleanOrNull }
                    ?: false
                mutableState.update {
                    it.copy(loaded = true, autoShowTour = !completed, saveFailed = false)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentLoad(generation, account)) return@launch
                loadingAccount = null
                mutableState.update { it.copy(loaded = true, autoShowTour = false) }
                if (error is MarinerError.Unauthorized) routeUnauthorized(account)
            }
        }
    }

    private suspend fun routeUnauthorized(account: AccountIdentity) {
        if (unauthorizedRouted) return
        if (sessionGateway.session.value?.let(AccountIdentity::from) != account) return
        unauthorizedRouted = true
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun isCurrentLoad(generation: Long, account: AccountIdentity): Boolean =
        generation == loadGeneration &&
            observedAccount == account &&
            sessionGateway.session.value?.let(AccountIdentity::from) == account

    private fun isCurrentCompletion(generation: Long, account: AccountIdentity): Boolean =
        generation == completionGeneration &&
            observedAccount == account &&
            sessionGateway.session.value?.let(AccountIdentity::from) == account

    private companion object {
        const val TOUR_COMPLETED_KEY = "onboarding.tour_completed"
    }
}

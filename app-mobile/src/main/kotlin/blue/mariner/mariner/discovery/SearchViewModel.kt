package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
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

/** Owns search input, submission and fenced result state. */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun onQueryChange(value: String) {
        mutableState.update { it.copy(query = value) }
    }

    fun submit() {
        val query = mutableState.value.query.trim()
        val operation = ++generation
        searchJob?.cancel()
        if (query.isEmpty()) {
            mutableState.update { it.copy(result = SearchResultState.Idle) }
            return
        }
        mutableState.update { it.copy(result = SearchResultState.Loading) }
        searchJob = viewModelScope.launch {
            try {
                val response = discoveryGateway.search(query)
                if (operation != generation) return@launch
                mutableState.update {
                    it.copy(
                        result = SearchResultState.Success(
                            items = response.items.mapNotNull(contentMapper::libraryEntry),
                            people = response.people.map(contentMapper::person),
                            suggestion = response.suggestion?.trim()?.takeIf(String::isNotEmpty),
                            total = response.total
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.update { it.copy(result = SearchResultState.Idle) }
                } else {
                    mutableState.update {
                        it.copy(
                            result = SearchResultState.Error(errorMessages.discoveryMessage(error))
                        )
                    }
                }
            }
        }
    }

    fun retry() {
        submit()
    }

    private fun resetForSessionChange() {
        generation += 1
        searchJob?.cancel()
        searchJob = null
        mutableState.value = SearchUiState()
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}

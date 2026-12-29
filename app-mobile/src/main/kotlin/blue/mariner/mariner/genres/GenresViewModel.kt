package blue.mariner.mariner.genres

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Loads the localized genre list with refresh, retry and session fencing. */
@HiltViewModel
class GenresViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(GenresUiState())
    val uiState: StateFlow<GenresUiState> = mutableState.asStateFlow()

    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        mutableState.value = GenresUiState()
    }

    fun load() = request(null)

    fun retry() = load()

    fun refresh() = request(mutableState.value.state as? GenresState.Loaded)

    private fun request(previous: GenresState.Loaded?) {
        if (sessionGateway.session.value == null) return
        requests.cancelAll()
        val pending = previous?.copy(isRefreshing = true, refreshError = null)
        mutableState.value = GenresUiState(pending ?: GenresState.Loading)
        requests.launch { isCurrent ->
            try {
                val genres = breadthGateway.genres()
                if (!isCurrent()) return@launch
                mutableState.value = GenresUiState(GenresState.Loaded(genres.map(mapper::genre)))
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.value = GenresUiState()
                    requests.unauthorized()
                    return@launch
                }
                val failed = previous?.copy(
                    isRefreshing = false,
                    refreshError = context.getString(R.string.genres_refreshFailed)
                ) ?: GenresState.Error(errorMessages.discoveryMessage(error))
                mutableState.value = GenresUiState(failed)
            }
        }
    }
}

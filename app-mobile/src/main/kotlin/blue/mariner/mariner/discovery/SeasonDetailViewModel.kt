package blue.mariner.mariner.discovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads season detail and its paginated episode list with stale response fencing. */
@HiltViewModel
class SeasonDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SeasonDetailUiState())
    val uiState: StateFlow<SeasonDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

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

    fun load(seasonId: String) {
        if (seasonId == currentId && mutableState.value.state !is SeasonDetailState.Error) return
        currentId = seasonId
        loadDetail(seasonId)
    }

    fun retry() {
        val seasonId = currentId ?: return
        loadDetail(seasonId)
    }

    fun loadMore() {
        val seasonId = currentId ?: return
        val loaded = mutableState.value.state as? SeasonDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        val operation = generation
        val offset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update {
            it.copy(state = loaded.copy(isLoadingMore = true, loadMoreError = null))
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = discoveryGateway.seasonItems(
                    seasonId,
                    offset = offset,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val current = mutableState.value.state as? SeasonDetailState.Loaded ?: return@launch
                val nextOffset = offset + page.items.size
                mutableState.update {
                    it.copy(
                        state = current.copy(
                            episodes = current.episodes + page.items.map(contentMapper::episode),
                            total = page.total,
                            nextOffset = nextOffset,
                            hasMore = page.items.isNotEmpty() &&
                                nextOffset.toLong() < page.total,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = SeasonDetailUiState(SeasonDetailState.Loading)
                } else {
                    val current =
                        mutableState.value.state as? SeasonDetailState.Loaded ?: return@launch
                    mutableState.update {
                        it.copy(
                            state = current.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(
                                    R.string.detail_episodesLoadMoreFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    private fun loadDetail(seasonId: String) {
        val operation = ++generation
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        mutableState.value = SeasonDetailUiState(SeasonDetailState.Loading)
        loadJob = viewModelScope.launch {
            try {
                val detail = discoveryGateway.season(seasonId)
                val page = discoveryGateway.seasonItems(
                    seasonId,
                    offset = 0,
                    limit = PAGE_SIZE
                )
                if (operation != generation) return@launch
                val nextOffset = page.items.size
                mutableState.value = SeasonDetailUiState(
                    SeasonDetailState.Loaded(
                        detail = contentMapper.seasonDetail(detail),
                        episodes = page.items.map(contentMapper::episode),
                        total = page.total,
                        nextOffset = nextOffset,
                        hasMore = page.items.isNotEmpty() && nextOffset.toLong() < page.total
                    )
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = SeasonDetailUiState(SeasonDetailState.Loading)
                } else {
                    mutableState.value = SeasonDetailUiState(
                        SeasonDetailState.Error(errorMessages.discoveryMessage(error))
                    )
                }
            }
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = null
        loadMoreJob = null
        currentId = null
        mutableState.value = SeasonDetailUiState()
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

    private companion object {
        const val PAGE_SIZE = 24
    }
}

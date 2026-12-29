package blue.mariner.mariner.genres

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.offsetPage
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Loads one genre's metadata and paginated titles with route-title fallback. */
@HiltViewModel
class GenreDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(GenreDetailUiState())
    val uiState: StateFlow<GenreDetailUiState> = mutableState.asStateFlow()

    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        mutableState.value = GenreDetailUiState()
    }

    fun load(genreId: String, name: String) {
        val current = mutableState.value
        if (genreId == current.genreId && current.state is GenreDetailState.Loaded) return
        requestPage(GenreDetailUiState(genreId, name), append = false)
    }

    fun retry() {
        val route = mutableState.value.copy(state = GenreDetailState.Loading)
        requestPage(route, append = false)
    }

    fun refresh() = requestPage(mutableState.value, append = false)

    fun loadMore() {
        val current = mutableState.value
        val loaded = current.state as? GenreDetailState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        requestPage(current, append = true)
    }

    private fun requestPage(route: GenreDetailUiState, append: Boolean) {
        if (route.genreId.isBlank() || sessionGateway.session.value == null) return
        requests.cancelAll()
        val current = route.state as? GenreDetailState.Loaded
        val previous = current?.takeIf { append }
        val offset = previous?.nextOffset ?: 0
        val pending = current?.copy(
            isRefreshing = !append,
            refreshError = previous?.refreshError,
            isLoadingMore = append,
            loadMoreError = null
        )
        mutableState.value = route.copy(state = pending ?: GenreDetailState.Loading)
        requests.launch { isCurrent ->
            try {
                val genre = if (append) {
                    previous?.genre
                } else {
                    val metadata = breadthGateway.genre(route.genreId)
                    requests.ensureCurrent()
                    mapper.genre(metadata)
                }
                val page = breadthGateway.genreItems(route.genreId, offset.toLong(), PAGE_SIZE)
                if (!isCurrent()) return@launch
                val progress = page.offsetPage(offset)
                val entries = page.items.mapNotNull(mapper::libraryEntry)
                val loaded = GenreDetailState.Loaded(
                    genre = genre,
                    entries = previous?.entries?.appendDistinctEntries(entries)
                        ?: entries.firstDistinctEntries(),
                    total = page.total,
                    nextOffset = progress.nextOffsetInt,
                    hasMore = progress.hasMore,
                    refreshError = previous?.refreshError
                )
                mutableState.value = route.copy(title = genre?.label ?: route.title, state = loaded)
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.value = route.copy(state = GenreDetailState.Loading)
                    requests.unauthorized()
                    return@launch
                }
                val failed = when {
                    pending == null -> GenreDetailState.Error(errorMessages.discoveryMessage(error))
                    append -> pending.copy(
                        isLoadingMore = false,
                        loadMoreError = context.getString(R.string.genres_detailLoadMoreFailed)
                    )
                    else -> pending.copy(
                        isRefreshing = false,
                        refreshError = context.getString(R.string.genres_detailRefreshFailed)
                    )
                }
                mutableState.value = route.copy(state = failed)
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20L
    }
}

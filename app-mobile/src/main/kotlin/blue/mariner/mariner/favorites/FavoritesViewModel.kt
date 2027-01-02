package blue.mariner.mariner.favorites

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.browsePage
import blue.mariner.mariner.discovery.BrowsePage
import blue.mariner.mariner.discovery.BrowsePager
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryListingViewModel
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Paginated favorites listing with filter/sort, fenced removal and session resets. */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: blue.mariner.mariner.discovery.DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<FavoritesUiState>(
    initial = FavoritesUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = mapper,
    context = context
) {
    private var queryRevision = 0L
    private var favoritesRevision = 0L
    private val pager = BrowsePager(
        requests = requests,
        state = { mutableState.value.state },
        publish = { page -> mutableState.update { it.copy(state = page) } },
        onUnauthorized = ::resetListing,
        errors = errorMessages,
        refreshFailure = context.getString(R.string.favorites_refreshFailed),
        appendFailure = context.getString(R.string.favorites_loadMoreFailed)
    ) { cursor, offset ->
        val request = listingRequest(BrowseScope(kind = "favorites"), 20L, cursor, offset)
        val page = breadthGateway.browseFavorites(request)
        BrowsePage(
            page.items.map(contentMapper::mediaItemEntry),
            page.total,
            page.browsePage(offset)
        )
    }

    override fun onSessionChanged() {
        pager.reset()
        queryRevision++
    }

    private fun resetListing() {
        queryRevision++
        pager.reset()
        mutableState.value = FavoritesUiState(query = query)
    }

    override fun reloadQuery() {
        resetListing()
        favoritesRevision = breadthGateway.favoritesRevision
        pager.load()
    }

    fun load() {
        if (mutableState.value.state == BrowseState.Loading && !pager.isLoading) {
            reloadQuery()
        } else {
            val revision = breadthGateway.favoritesRevision
            pager.resume(invalidated = revision != favoritesRevision)
            favoritesRevision = revision
        }
    }

    fun retry() = reloadQuery()

    fun refresh() {
        mutableState.update { it.copy(itemErrors = emptyMap()) }
        pager.refresh()
    }

    fun loadMore() = pager.append()

    fun removeFavorite(itemId: String) {
        val current = mutableState.value
        if (itemId.isBlank() ||
            current.state !is BrowseState.Loaded ||
            itemId in current.busyItemIds
        ) {
            return
        }
        val operation = queryRevision
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, itemErrors = it.itemErrors - itemId)
        }
        requests.launch { isCurrent ->
            try {
                breadthGateway.removeFavorite(itemId)
                if (!isCurrent() || operation != queryRevision) return@launch
                val loaded = mutableState.value.state as? BrowseState.Loaded
                val removed = loaded?.withoutFavorite(itemId)
                if (removed !== loaded) pager.cancel()
                mutableState.update {
                    it.copy(state = removed ?: it.state, busyItemIds = it.busyItemIds - itemId)
                }
                if (removed !== loaded && loaded?.isRefreshing == true) pager.refresh()
            } catch (error: MarinerError) {
                if (!isCurrent() || operation != queryRevision) return@launch
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
                    return@launch
                }
                val message = context.getString(R.string.favorites_removeFailed)
                mutableState.update {
                    it.copy(
                        busyItemIds = it.busyItemIds - itemId,
                        itemErrors = it.itemErrors + (itemId to message)
                    )
                }
            }
        }
    }
}

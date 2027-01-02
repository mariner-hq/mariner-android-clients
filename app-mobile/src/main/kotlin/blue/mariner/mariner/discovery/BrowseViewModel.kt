package blue.mariner.mariner.discovery

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.browsePage
import blue.mariner.mariner.core.playback.MusicTrack
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.update

/** Loads one library page by page with filter/sort and stale response fencing. */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    breadthGateway: DiscoveryBreadthGateway = DiscoveryBreadthGateway.Unavailable,
    mapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        contentMapper,
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<BrowseUiState>(
    initial = BrowseUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = mapper,
    context = context
) {
    private var currentRequest: LibraryRequest? = null
    private val pager = BrowsePager(
        requests = requests,
        state = { mutableState.value.state },
        publish = { page -> mutableState.update { it.copy(state = page) } },
        onUnauthorized = ::resetForSessionChange,
        errors = errorMessages,
        refreshFailure = context.getString(R.string.browse_refreshFailed),
        appendFailure = context.getString(R.string.browse_loadMoreFailed)
    ) { cursor, offset ->
        val library = BrowseScope(kind = "library", id = requireNotNull(currentRequest).id)
        val page = discoveryGateway.browse(listingRequest(library, 24L, cursor, offset))
        // Cards coalesce repeated items. Capture playable occurrences before that step.
        val tracks = mutableListOf<MusicTrack>()
        val entries = page.items.mapNotNull { entry ->
            val card = contentMapper.libraryEntry(entry) ?: return@mapNotNull null
            val item = entry.item
            if (entry.kind == "music" &&
                item != null &&
                item.missingSince == null &&
                item.id.isNotBlank()
            ) {
                tracks.add(MusicTrack(item.id, card.title))
            }
            card
        }
        BrowsePage(entries, page.total, page.browsePage(offset), tracks.toList())
    }

    override fun reloadQuery() {
        if (currentRequest != null) pager.load()
    }

    fun load(libraryId: String, libraryName: String, libraryType: String) {
        val request = LibraryRequest(libraryId, libraryName, libraryType)
        if (request == currentRequest) return pager.resume()
        currentRequest = request
        mutableState.value = BrowseUiState(
            libraryTitle = contentMapper.libraryTitle(request.name),
            typeLabel = contentMapper.libraryTypeLabel(request.type),
            libraryType = request.type,
            query = query
        )
        pager.load()
    }

    fun retry() {
        if (mutableState.value.state !is BrowseState.Loading) reloadQuery()
    }

    fun refresh() {
        if (currentRequest != null) pager.refresh()
    }

    fun loadMore() = pager.append()

    override fun onSessionChanged() {
        pager.reset()
        currentRequest = null
    }

    private fun resetForSessionChange() {
        pager.reset()
        currentRequest = null
        mutableState.value = BrowseUiState()
    }

    private data class LibraryRequest(val id: String, val name: String, val type: String)
}

package blue.mariner.mariner.tv.browse

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.browsePage
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvDiscoveryRequests
import blue.mariner.mariner.tv.discovery.TvLibraryKind
import blue.mariner.mariner.tv.discovery.appendDistinctEntries
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.gateway.TvServerIds
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Lists libraries from /home and pages one library via POST /browse. */
@HiltViewModel
class TvBrowseViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    private val discoveryMapper: TvDiscoveryMapper,
    errorMessages: TvErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvBrowseUiState())
    val uiState: StateFlow<TvBrowseUiState> = mutableState.asStateFlow()

    private var started = false
    private val requests = TvDiscoveryRequests(viewModelScope, sessionGateway, errorMessages) {
        started = false
        mutableState.value = TvBrowseUiState()
    }
    private val libraries = requests.slot()
    private val entries = requests.slot()

    fun loadLibraries() {
        if (started && mutableState.value.libraries !is TvLibrariesState.Error) return
        started = true
        refreshLibraries()
    }

    fun retryLibraries() {
        if (mutableState.value.libraries !is TvLibrariesState.Error) return
        started = true
        refreshLibraries()
    }

    fun refreshLibraries() {
        if (sessionGateway.session.value == null) return
        val previous = mutableState.value.libraries as? TvLibrariesState.Loaded
        if (previous?.isRefreshing == true) return
        fun publish(value: TvLibrariesState) {
            mutableState.update { it.copy(libraries = value) }
        }
        publish(
            previous?.copy(isRefreshing = true, refreshError = null) ?: TvLibrariesState.Loading
        )
        libraries.replace(
            fetch = {
                val home = gateway.home()
                val recent = home.recentlyAdded.associateBy { it.library.id }
                val rows = home.libraries
                    .filter { TvServerIds.isValid(it.id) }
                    .distinctBy { it.id }
                    .map { library ->
                        val covers = recent[library.id]?.recentlyAdded.orEmpty().asSequence()
                            .mapNotNull(discoveryMapper::libraryEntry)
                            .flatMap { listOfNotNull(it.backdropPath, it.posterPath) }
                            .distinct()
                            .take(MAX_COVER_CANDIDATES)
                            .toList()
                        mapLibrary(library, covers)
                    }
                TvLibrariesState.Loaded(rows)
            },
            failure = { message ->
                publish(
                    previous?.copy(
                        isRefreshing = false,
                        refreshError = context.getString(R.string.tvBrowse_refreshFailed)
                    ) ?: TvLibrariesState.Error(message)
                )
            },
            success = ::publish
        )
    }

    fun openLibrary(library: TvLibraryUi) {
        if (!TvServerIds.isValid(library.id)) return
        if (mutableState.value.selectedLibrary?.id == library.id &&
            mutableState.value.entries !is TvEntriesState.Error
        ) {
            return
        }
        loadEntries(library)
    }

    fun closeLibrary() {
        entries.cancel()
        mutableState.update { it.copy(selectedLibrary = null, entries = TvEntriesState.None) }
    }

    fun retryEntries() {
        if (mutableState.value.entries !is TvEntriesState.Error) return
        val library = mutableState.value.selectedLibrary ?: return
        loadEntries(library)
    }

    fun refreshEntries() {
        val current = mutableState.value
        val library = current.selectedLibrary ?: return
        val loaded = current.entries as? TvEntriesState.Loaded ?: return
        if (!loaded.isRefreshing) loadEntries(library, loaded)
    }

    fun loadMore() {
        val current = mutableState.value
        val library = current.selectedLibrary ?: return
        val loaded = current.entries as? TvEntriesState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore || loaded.isRefreshing) return
        loadEntries(library, loaded, append = true)
    }

    private fun loadEntries(
        library: TvLibraryUi,
        previous: TvEntriesState.Loaded? = null,
        append: Boolean = false
    ) {
        val base = previous?.takeIf { append }
        val offset = base?.nextOffset ?: 0L
        val cursor = base?.nextCursor
        val pending = previous?.copy(
            isRefreshing = !append,
            refreshError = if (append) previous.refreshError else null,
            isLoadingMore = append,
            loadMoreError = null
        )
        fun publish(value: TvEntriesState) {
            mutableState.update { it.copy(selectedLibrary = library, entries = value) }
        }
        publish(pending ?: TvEntriesState.Loading)
        entries.replace(
            fetch = {
                val page = gateway.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = SCOPE_KIND, id = library.id),
                        cursor = cursor,
                        offset = if (cursor == null) offset else null,
                        limit = PAGE_SIZE
                    )
                )
                val window = page.browsePage(offset)
                val incoming = page.items.mapNotNull(discoveryMapper::libraryEntry)
                val advances = window.nextCursor?.let { it != cursor }
                    ?: (window.nextOffset > offset)
                TvEntriesState.Loaded(
                    entries = base?.entries.orEmpty().appendDistinctEntries(incoming),
                    total = page.total,
                    nextOffset = window.nextOffset,
                    hasMore = window.hasMore && advances,
                    nextCursor = window.nextCursor,
                    refreshError = base?.refreshError
                )
            },
            failure = { message ->
                val failed = when {
                    pending == null -> TvEntriesState.Error(message)
                    append -> pending.copy(
                        isLoadingMore = false,
                        loadMoreError = context.getString(R.string.tvBrowse_loadMoreFailed)
                    )
                    else -> pending.copy(
                        isRefreshing = false,
                        refreshError = context.getString(R.string.tvBrowse_refreshLibraryFailed)
                    )
                }
                publish(failed)
            },
            success = ::publish
        )
    }

    private fun mapLibrary(library: MediaLibrary, covers: List<String>): TvLibraryUi {
        val typeLabel = discoveryMapper.libraryTypeLabel(library.type)
        val countLabel = if (TvLibraryKind.from(library.type) == TvLibraryKind.Shows) {
            context.getString(R.string.tvHome_showCount, library.itemCount)
        } else {
            context.getString(R.string.tvCommon_itemCount, library.itemCount)
        }
        return TvLibraryUi(
            id = library.id,
            name = discoveryMapper.libraryTitle(library.name),
            type = library.type,
            typeLabel = typeLabel,
            countLabel = countLabel,
            coverCandidates = covers
        )
    }

    private companion object {
        const val SCOPE_KIND = "library"
        const val PAGE_SIZE = 24L
        const val MAX_COVER_CANDIDATES = 8
    }
}

package blue.mariner.mariner.people

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.browsePage
import blue.mariner.mariner.discovery.BrowsePage
import blue.mariner.mariner.discovery.BrowsePager
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryListingViewModel
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads a person record and filtered, sorted credits independently with route-name resilience. */
@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    discoveryGateway: DiscoveryGateway,
    sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context,
    smartPlaylistMapper: SmartPlaylistUiMapper = SmartPlaylistUiMapper(
        context,
        blue.mariner.mariner.discovery.DiscoveryContentMapper(context),
        GenreLabels(context)
    )
) : DiscoveryListingViewModel<PersonDetailUiState>(
    initial = PersonDetailUiState(),
    queryOf = { it.query },
    withQuery = { state, query -> state.copy(query = query) },
    sessionGateway = sessionGateway,
    breadthGateway = breadthGateway,
    discoveryGateway = discoveryGateway,
    mapper = smartPlaylistMapper,
    context = context
) {
    private val currentId: String?
        get() = mutableState.value.personId.takeIf { it.isNotBlank() }
    private var personJob: Job? = null
    private val credits = BrowsePager(
        requests = requests,
        state = { mutableState.value.credits },
        publish = { page -> mutableState.update { it.copy(credits = page) } },
        errors = errorMessages,
        appendFailure = context.getString(R.string.people_detailCreditsLoadMoreFailed)
    ) { cursor, offset ->
        val person = BrowseScope(kind = "person", id = requireNotNull(currentId))
        val page = breadthGateway.browse(listingRequest(person, 20L, cursor, offset))
        BrowsePage(page.items.mapNotNull(mapper::libraryEntry), page.total, page.browsePage(offset))
    }

    override fun reloadQuery() {
        if (currentId != null) credits.load()
    }

    override fun onSessionChanged() = credits.reset()

    fun load(personId: String, name: String) {
        if (personId.isBlank()) return
        if (personId == currentId) return credits.resume()
        val isNewPerson = personId != currentId
        if (isNewPerson) {
            filterController.reset()
        }
        val query = if (isNewPerson) {
            DiscoveryQueryUi(
                sort = DiscoverySortDraft.titleAsc(),
                layout = DiscoveryLayout.List
            )
        } else {
            mutableState.value.query
        }
        mutableState.value = PersonDetailUiState(
            personId = personId,
            routeName = name,
            person = PersonRecordState.Loading,
            credits = BrowseState.Loading,
            query = query
        )
        startPerson(personId)
        credits.load()
    }

    fun retryPerson() {
        val personId = currentId ?: return
        startPerson(personId)
    }

    fun retryCredits() {
        if ((mutableState.value.credits as? BrowseState.Loaded)?.refreshError != null) {
            credits.refresh()
        } else {
            reloadQuery()
        }
    }

    fun loadMoreCredits() = credits.append()

    private fun startPerson(personId: String) {
        personJob?.cancel()
        mutableState.update { state ->
            state.copy(person = PersonRecordState.Loading)
        }
        personJob = requests.launch { isCurrent ->
            try {
                val person = breadthGateway.person(personId)
                if (!isCurrent()) return@launch
                mutableState.update { state ->
                    state.copy(person = PersonRecordState.Loaded(mapper.person(person)))
                }
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
                } else {
                    mutableState.update { state ->
                        state.copy(
                            person = PersonRecordState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }
}

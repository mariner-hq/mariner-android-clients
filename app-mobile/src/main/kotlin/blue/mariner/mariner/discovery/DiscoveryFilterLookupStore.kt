package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.smartplaylists.SmartPlaylistChoiceUi
import blue.mariner.mariner.smartplaylists.SmartPlaylistEditorLookups
import blue.mariner.mariner.smartplaylists.SmartPlaylistLookupNames
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleSummary
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import blue.mariner.mariner.smartplaylists.loadSmartPlaylistEditorLookups
import blue.mariner.mariner.smartplaylists.searchSmartPlaylistPeople
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** Independent, replaceable lookup jobs bound to the listing session. */
internal class DiscoveryFilterLookupStore(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val discoveryGateway: DiscoveryGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val failureMessage: String,
    private val lookupFailureMessage: String,
    private val requests: DiscoveryBreadthRequests,
    private val signedIn: () -> Boolean
) {
    private val mutableState = MutableStateFlow(DiscoveryFilterLookupUi())
    val state: StateFlow<DiscoveryFilterLookupUi> = mutableState.asStateFlow()

    private var loadedLookups = false
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var namesJob: Job? = null

    fun reset() {
        loadJob?.cancel()
        searchJob?.cancel()
        namesJob?.cancel()
        loadJob = null
        searchJob = null
        namesJob = null
        loadedLookups = false
        mutableState.value = DiscoveryFilterLookupUi()
    }

    fun loadLookups() {
        if (!signedIn() || loadedLookups || loadJob?.isActive == true) return
        mutableState.update { state ->
            state.copy(
                lookups = state.lookups.copy(genresLoading = true, librariesLoading = true),
                lookupsError = null
            )
        }
        loadJob = requests.launch { isCurrent ->
            val result = loadSmartPlaylistEditorLookups(
                breadthGateway = breadthGateway,
                mapper = mapper,
                isCurrent = isCurrent
            ) ?: return@launch
            if (!isCurrent()) return@launch
            if (result.unauthorized) {
                mutableState.update { state ->
                    state.copy(
                        lookups = state.lookups.copy(
                            genresLoading = false,
                            librariesLoading = false
                        )
                    )
                }
                requests.unauthorized()
                return@launch
            }
            val failed = result.genreChoices == null || result.libraryChoices == null
            loadedLookups = !failed
            mutableState.update { state ->
                val lookups = state.lookups.copy(
                    genres = result.genreChoices ?: state.lookups.genres,
                    libraries = result.libraryChoices ?: state.lookups.libraries,
                    genresLoading = false,
                    librariesLoading = false
                )
                state.copy(
                    lookups = lookups,
                    lookupNames = lookupNames(lookups),
                    lookupsError = lookupFailureMessage.takeIf { failed }
                )
            }
        }
    }

    fun retryLookups() {
        if (loadJob?.isActive == true) return
        loadedLookups = false
        loadLookups()
    }

    fun onPersonQueryChange(query: String) {
        mutableState.update { state ->
            state.copy(
                personQuery = query,
                lookups = state.lookups.copy(
                    personResults = emptyList(),
                    personResultsQuery = "",
                    searchLoading = false,
                    searchError = null
                )
            )
        }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (!signedIn() || trimmed.length < 2) {
            searchJob = null
            return
        }
        mutableState.update { state ->
            state.copy(lookups = state.lookups.copy(searchLoading = true, searchError = null))
        }
        searchJob = requests.launch { isCurrent ->
            val result = searchSmartPlaylistPeople(
                discoveryGateway = discoveryGateway,
                mapper = mapper,
                query = trimmed,
                debounceMillis = SEARCH_DEBOUNCE_MS,
                failureMessage = failureMessage,
                isCurrent = isCurrent
            ) ?: return@launch
            if (!isCurrent()) return@launch
            when {
                result.unauthorized -> {
                    requests.unauthorized()
                    clearSearchResults(error = null)
                }
                result.errorMessage != null -> clearSearchResults(error = result.errorMessage)
                else -> {
                    val choices: List<SmartPlaylistChoiceUi> = result.results
                    mutableState.update { state ->
                        val names = state.lookups.personNames +
                            choices.associate { it.id to it.label }
                        val lookups = state.lookups.copy(
                            personResults = choices,
                            personResultsQuery = trimmed,
                            personNames = names,
                            searchLoading = false,
                            searchError = null
                        )
                        state.copy(lookups = lookups, lookupNames = lookupNames(lookups))
                    }
                }
            }
        }
    }

    fun clearPersonSearch() {
        searchJob?.cancel()
        searchJob = null
        clearSearchResults(error = null, clearQuery = true)
    }

    fun ensurePersonNames(rules: JsonElement?) {
        val ids = SmartPlaylistRuleSummary.personIds(rules)
        val known = mutableState.value.lookups.personNames
        val missing = ids.filterNot { known.containsKey(it) }
        if (!signedIn() || missing.isEmpty()) return
        namesJob?.cancel()
        namesJob = requests.launch { isCurrent ->
            for (id in missing) {
                if (!isCurrent()) return@launch
                try {
                    val person = breadthGateway.person(id)
                    if (!isCurrent()) return@launch
                    val label = mapper.personChoice(person).label
                    mutableState.update { state ->
                        val lookups = state.lookups.copy(
                            personNames = state.lookups.personNames + (id to label)
                        )
                        state.copy(lookups = lookups, lookupNames = lookupNames(lookups))
                    }
                } catch (error: MarinerError) {
                    if (!isCurrent()) return@launch
                    if (error is MarinerError.Unauthorized) {
                        requests.unauthorized()
                        return@launch
                    }
                }
            }
        }
    }

    private fun clearSearchResults(error: String?, clearQuery: Boolean = false) {
        mutableState.update { state ->
            val lookups = state.lookups.copy(
                personResults = emptyList(),
                personResultsQuery = "",
                searchLoading = false,
                searchError = error
            )
            state.copy(
                personQuery = if (clearQuery) "" else state.personQuery,
                lookups = lookups,
                lookupNames = lookupNames(lookups)
            )
        }
    }

    private fun lookupNames(lookups: SmartPlaylistEditorLookups): SmartPlaylistLookupNames =
        SmartPlaylistLookupNames(
            genreNames = lookups.genres.associate { it.id to it.label },
            libraryNames = lookups.libraries.associate { it.id to it.label },
            personNames = lookups.personNames
        )

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

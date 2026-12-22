package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.smartplaylists.SmartPlaylistChoiceUi
import blue.mariner.mariner.smartplaylists.SmartPlaylistEditorLookups
import blue.mariner.mariner.smartplaylists.SmartPlaylistLookupNames
import blue.mariner.mariner.smartplaylists.SmartPlaylistRuleSummary
import blue.mariner.mariner.smartplaylists.SmartPlaylistUiMapper
import blue.mariner.mariner.smartplaylists.loadSmartPlaylistEditorLookups
import blue.mariner.mariner.smartplaylists.searchSmartPlaylistPeople
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * Session-fenced genre, library and person lookups for the shared discovery
 * filter sheet. Genre/library lookups load once per session account on demand
 * and surface failures with retry; person search is debounced, fenced by
 * generation and captured account, and never storms.
 */
internal class DiscoveryFilterLookupStore(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val discoveryGateway: DiscoveryGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val failureMessage: String,
    private val lookupFailureMessage: String,
    private val scope: CoroutineScope,
    private val currentAccount: () -> AccountIdentity?,
    private val onUnauthorized: () -> Unit
) {
    private val mutableState = MutableStateFlow(DiscoveryFilterLookupUi())
    val state: StateFlow<DiscoveryFilterLookupUi> = mutableState.asStateFlow()

    private var generation = 0L
    private var searchGeneration = 0L
    private var namesGeneration = 0L
    private var loadedLookups = false
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var namesJob: Job? = null

    fun reset() {
        generation += 1
        searchGeneration += 1
        namesGeneration += 1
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
        if (loadedLookups || loadJob?.isActive == true) return
        val operation = ++generation
        val account = currentAccount()
        mutableState.update { state ->
            state.copy(
                lookups = state.lookups.copy(genresLoading = true, librariesLoading = true),
                lookupsError = null
            )
        }
        loadJob = scope.launch {
            val result = loadSmartPlaylistEditorLookups(
                breadthGateway = breadthGateway,
                mapper = mapper,
                isCurrent = { operation == generation && isCurrentAccount(account) }
            ) ?: return@launch
            if (operation != generation || !isCurrentAccount(account)) return@launch
            if (result.unauthorized) {
                mutableState.update { state ->
                    state.copy(
                        lookups = state.lookups.copy(
                            genresLoading = false,
                            librariesLoading = false
                        )
                    )
                }
                onUnauthorized()
                return@launch
            }
            val failed = result.genreChoices == null || result.libraryChoices == null
            if (failed) {
                loadedLookups = false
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
                        lookupsError = lookupFailureMessage
                    )
                }
            } else {
                loadedLookups = true
                mutableState.update { state ->
                    val lookups = state.lookups.copy(
                        genres = result.genreChoices.orEmpty(),
                        libraries = result.libraryChoices.orEmpty(),
                        genresLoading = false,
                        librariesLoading = false
                    )
                    state.copy(
                        lookups = lookups,
                        lookupNames = lookupNames(lookups),
                        lookupsError = null
                    )
                }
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
        val operation = ++searchGeneration
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            searchJob = null
            return
        }
        val account = currentAccount()
        mutableState.update { state ->
            state.copy(lookups = state.lookups.copy(searchLoading = true, searchError = null))
        }
        searchJob = scope.launch {
            val result = searchSmartPlaylistPeople(
                discoveryGateway = discoveryGateway,
                mapper = mapper,
                query = trimmed,
                debounceMillis = SEARCH_DEBOUNCE_MS,
                failureMessage = failureMessage,
                isCurrent = { operation == searchGeneration && isCurrentAccount(account) }
            ) ?: return@launch
            if (operation != searchGeneration || !isCurrentAccount(account)) return@launch
            when {
                result.unauthorized -> {
                    onUnauthorized()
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
        searchGeneration += 1
        searchJob?.cancel()
        searchJob = null
        clearSearchResults(error = null, clearQuery = true)
    }

    fun ensurePersonNames(rules: JsonElement?) {
        val ids = SmartPlaylistRuleSummary.personIds(rules)
        val known = mutableState.value.lookups.personNames
        val missing = ids.filterNot { known.containsKey(it) }
        if (missing.isEmpty()) return
        val account = currentAccount() ?: return
        namesJob?.cancel()
        val operation = ++namesGeneration
        namesJob = scope.launch {
            for (id in missing) {
                if (operation != namesGeneration || !isCurrentAccount(account)) return@launch
                try {
                    val person = breadthGateway.person(id)
                    if (operation != namesGeneration || !isCurrentAccount(account)) {
                        return@launch
                    }
                    val label = mapper.personChoice(person).label
                    mutableState.update { state ->
                        val lookups = state.lookups.copy(
                            personNames = state.lookups.personNames + (id to label)
                        )
                        state.copy(lookups = lookups, lookupNames = lookupNames(lookups))
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (operation != namesGeneration || !isCurrentAccount(account)) {
                        return@launch
                    }
                    if (error is MarinerError.Unauthorized) {
                        onUnauthorized()
                        return@launch
                    }
                }
            }
        }
    }

    private fun isCurrentAccount(account: AccountIdentity?): Boolean =
        account != null && currentAccount() == account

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

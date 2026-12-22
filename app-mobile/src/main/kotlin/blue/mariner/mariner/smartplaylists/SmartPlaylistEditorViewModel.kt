package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns the smart-playlist editor draft, lookups, debounced preview and save flows. */
@HiltViewModel
class SmartPlaylistEditorViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistEditorUiState())
    val uiState: StateFlow<SmartPlaylistEditorUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var previewGeneration: Long = 0L
    private var searchGeneration: Long = 0L
    private var namesGeneration: Long = 0L
    private var currentRequest: LoadRequest? = null
    private var loadJob: Job? = null
    private var lookupJob: Job? = null
    private var previewJob: Job? = null
    private var searchJob: Job? = null
    private var namesJob: Job? = null
    private var saveJob: Job? = null
    private var unauthorizedHandled = false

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

    fun load(playlistId: String?, fallbackName: String?) {
        val request = LoadRequest(playlistId, fallbackName)
        if (request == currentRequest && mutableState.value.draft != null) return
        currentRequest = request
        val operation = ++generation
        loadJob?.cancel()
        lookupJob?.cancel()
        previewJob?.cancel()
        namesJob?.cancel()
        searchJob?.cancel()
        if (playlistId == null) {
            mutableState.value = SmartPlaylistEditorUiState(
                playlistId = null,
                name = fallbackName.orEmpty(),
                draft = SmartPlaylistDraft(null, null),
                loading = false
            )
            loadLookups(operation)
            schedulePreview()
            return
        }
        mutableState.value = SmartPlaylistEditorUiState(
            playlistId = playlistId,
            name = fallbackName.orEmpty(),
            draft = null,
            loading = true
        )
        loadJob = viewModelScope.launch {
            try {
                val playlist = breadthGateway.smartPlaylist(playlistId)
                if (operation != generation) return@launch
                val draft = mapper.draft(playlist)
                mutableState.update { state ->
                    state.copy(
                        playlistId = playlist.id,
                        name = playlist.name,
                        draft = draft,
                        loading = false,
                        loadError = null
                    )
                }
                loadLookups(operation)
                schedulePreview()
                ensurePersonNames()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(loading = false) }
                } else {
                    mutableState.update {
                        it.copy(
                            loading = false,
                            loadError = errorMessages.discoveryMessage(error)
                        )
                    }
                }
            }
        }
    }

    fun onNameChange(value: String) {
        mutableState.update { it.copy(name = value, saveError = null) }
    }

    fun addClause(groupId: String) = updateDraft { it.addClause(groupId) }
    fun addGroup(groupId: String) = updateDraft { it.addGroup(groupId) }
    fun setConjunction(groupId: String, conjunction: SmartPlaylistConjunction) =
        updateDraft { it.setConjunction(groupId, conjunction) }

    fun removeNode(nodeId: String) = updateDraft { it.removeNode(nodeId) }
    fun updateClauseField(nodeId: String, field: SmartPlaylistRuleField) =
        updateDraft { it.updateClause(nodeId) { clause -> clause.withField(field) } }

    fun updateClauseOperator(nodeId: String, operator: SmartPlaylistFilterOperator) =
        updateDraft { it.updateClause(nodeId) { clause -> clause.withOperator(operator) } }

    fun onTextValueChange(nodeId: String, text: String) =
        updateDraft { it.withTextClause(nodeId, text) }

    fun onNumberValueChange(nodeId: String, text: String) =
        updateDraft { it.withNumberClause(nodeId, text) }

    fun onBoolValueChange(nodeId: String, value: Boolean) =
        updateDraft { it.withBoolClause(nodeId, value) }

    fun toggleListValue(nodeId: String, value: String) =
        updateDraft { it.withListToggle(nodeId, value) }

    fun updateProvider(nodeId: String, provider: String) =
        updateDraft { it.withProvider(nodeId, provider) }

    fun updateMetric(nodeId: String, metric: String) = updateDraft { it.withMetric(nodeId, metric) }

    fun onProviderThresholdChange(nodeId: String, text: String) =
        updateDraft { it.withProviderThreshold(nodeId, text) }

    fun addSort() = updateDraft { it.addSort() }

    fun updateSortField(id: String, field: SmartPlaylistSortField) =
        updateDraft { it.updateSortField(id, field) }

    fun toggleSortDirection(id: String) = updateDraft { it.toggleSortDirection(id) }

    fun removeSort(id: String) = updateDraft { it.removeSort(id) }

    fun onPersonQueryChange(query: String) {
        mutableState.update { state ->
            state.copy(
                personQuery = query,
                lookups = state.lookups.copy(searchError = null)
            )
        }
        searchJob?.cancel()
        val trimmed = query.trim()
        val operation = ++searchGeneration
        if (trimmed.length < 2) {
            mutableState.update { state ->
                state.copy(
                    lookups = state.lookups.copy(
                        personResults = emptyList(),
                        searchLoading = false,
                        searchError = null
                    )
                )
            }
            return
        }
        mutableState.update { state ->
            state.copy(lookups = state.lookups.copy(searchLoading = true, searchError = null))
        }
        val account = currentAccount()
        searchJob = viewModelScope.launch {
            try {
                delay(SEARCH_DEBOUNCE_MS)
                if (operation != searchGeneration || currentAccount() != account) return@launch
                val response = discoveryGateway.search(
                    query = trimmed,
                    type = null,
                    offset = 0,
                    limit = 8
                )
                if (operation != searchGeneration || currentAccount() != account) return@launch
                val choices = response.people.map(mapper::personChoice)
                mutableState.update { state ->
                    val names = state.lookups.personNames + choices.associate { it.id to it.label }
                    state.copy(
                        lookups = state.lookups.copy(
                            personResults = choices,
                            personNames = names,
                            searchLoading = false,
                            searchError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != searchGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { state ->
                        state.copy(lookups = state.lookups.copy(searchLoading = false))
                    }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            lookups = state.lookups.copy(
                                searchLoading = false,
                                searchError = context.getString(
                                    R.string.smartPlaylists_rulePersonSearchFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun retryPreview() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch { runPreview() }
    }

    fun save() {
        val state = mutableState.value
        val draft = state.draft ?: return
        val trimmed = state.name.trim()
        if (trimmed.isEmpty() || state.saving) return
        val operation = generation
        val account = currentAccount()
        mutableState.update { it.copy(saving = true, saveError = null) }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            try {
                val request = SmartPlaylistRequest(
                    name = trimmed,
                    rules = draft.requestRules(),
                    sorts = draft.sorts
                )
                val playlistId = state.playlistId
                if (playlistId != null) {
                    breadthGateway.updateSmartPlaylist(playlistId, request)
                } else {
                    breadthGateway.createSmartPlaylist(request)
                }
                if (operation != generation || currentAccount() != account) return@launch
                mutableState.update {
                    it.copy(saving = false, saveError = null, saved = true)
                }
                changeSignal.notifyChanged()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation || currentAccount() != account) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(saving = false) }
                } else {
                    val message = when {
                        error is MarinerError.Server && error.statusCode == 422 ->
                            context.getString(R.string.smartPlaylists_saveInvalid)
                        error is MarinerError.Network -> errorMessages.discoveryMessage(error)
                        else -> context.getString(R.string.smartPlaylists_saveFailed)
                    }
                    mutableState.update { it.copy(saving = false, saveError = message) }
                }
            }
        }
    }

    private fun updateDraft(transform: (SmartPlaylistDraft) -> SmartPlaylistDraft) {
        val current = mutableState.value.draft ?: return
        val updated = transform(current)
        if (updated == current) return
        mutableState.update { it.copy(draft = updated, saveError = null) }
        ensurePersonNames()
        schedulePreview()
    }

    private fun schedulePreview() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(PREVIEW_DEBOUNCE_MS)
            runPreview()
        }
    }

    private suspend fun runPreview() {
        val draft = mutableState.value.draft ?: return
        val operation = ++previewGeneration
        val account = currentAccount()
        mutableState.update { it.copy(preview = SmartPlaylistPreviewUi.Loading) }
        try {
            val page = discoveryGateway.browse(
                BrowseRequest(
                    scope = BrowseScope(kind = "all"),
                    filter = draft.previewRules,
                    sorts = draft.sorts,
                    offset = 0L,
                    limit = 1L
                )
            )
            if (operation != previewGeneration || currentAccount() != account) return
            mutableState.update { it.copy(preview = SmartPlaylistPreviewUi.Count(page.total)) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (operation != previewGeneration || currentAccount() != account) return
            if (error is MarinerError.Unauthorized) {
                handleUnauthorizedOnce()
                mutableState.update { it.copy(preview = SmartPlaylistPreviewUi.Idle) }
            } else {
                mutableState.update {
                    it.copy(
                        preview = SmartPlaylistPreviewUi.Failed(
                            context.getString(R.string.smartPlaylists_previewFailed)
                        )
                    )
                }
            }
        }
    }

    private fun loadLookups(operation: Long) {
        val account = currentAccount()
        lookupJob?.cancel()
        mutableState.update { state ->
            state.copy(
                lookups = state.lookups.copy(genresLoading = true, librariesLoading = true)
            )
        }
        lookupJob = viewModelScope.launch {
            try {
                val genres = breadthGateway.genres()
                if (operation != generation || currentAccount() != account) return@launch
                mutableState.update { state ->
                    state.copy(
                        lookups = state.lookups.copy(
                            genres = mapper.genreChoices(genres),
                            genresLoading = false
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    return@launch
                }
                mutableState.update { state ->
                    state.copy(lookups = state.lookups.copy(genresLoading = false))
                }
            }
            try {
                val libraries = breadthGateway.libraries()
                if (operation != generation || currentAccount() != account) return@launch
                mutableState.update { state ->
                    state.copy(
                        lookups = state.lookups.copy(
                            libraries = mapper.libraryChoices(libraries),
                            librariesLoading = false
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    return@launch
                }
                mutableState.update { state ->
                    state.copy(lookups = state.lookups.copy(librariesLoading = false))
                }
            }
        }
    }

    private fun ensurePersonNames() {
        val draft = mutableState.value.draft ?: return
        val known = mutableState.value.lookups.personNames
        val missing = draft.personIds().filterNot { known.containsKey(it) }
        if (missing.isEmpty()) return
        val operation = generation
        val account = currentAccount()
        val namesOperation = ++namesGeneration
        namesJob?.cancel()
        namesJob = viewModelScope.launch {
            for (id in missing) {
                if (namesOperation != namesGeneration ||
                    operation != generation ||
                    currentAccount() != account
                ) {
                    return@launch
                }
                try {
                    val person = breadthGateway.person(id)
                    val choice = mapper.personChoice(person)
                    mutableState.update { state ->
                        state.copy(
                            lookups = state.lookups.copy(
                                personNames = state.lookups.personNames + (id to choice.label)
                            )
                        )
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (error is MarinerError.Unauthorized) {
                        handleUnauthorizedOnce()
                        return@launch
                    }
                }
            }
        }
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun resetForSessionChange() {
        generation += 1
        previewGeneration += 1
        searchGeneration += 1
        namesGeneration += 1
        loadJob?.cancel()
        lookupJob?.cancel()
        previewJob?.cancel()
        searchJob?.cancel()
        namesJob?.cancel()
        saveJob?.cancel()
        loadJob = null
        lookupJob = null
        previewJob = null
        searchJob = null
        namesJob = null
        saveJob = null
        currentRequest = null
        unauthorizedHandled = false
        mutableState.value = SmartPlaylistEditorUiState()
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    private data class LoadRequest(val playlistId: String?, val fallbackName: String?)

    private companion object {
        const val PREVIEW_DEBOUNCE_MS = 300L
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

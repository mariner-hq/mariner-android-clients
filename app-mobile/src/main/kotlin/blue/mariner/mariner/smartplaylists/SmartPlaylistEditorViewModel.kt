package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.error.MarinerErrorMessages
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
    sessionGateway: SessionGateway,
    private val mapper: SmartPlaylistUiMapper,
    private val errorMessages: MarinerErrorMessages,
    private val changeSignal: SmartPlaylistChangeSignal,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(SmartPlaylistEditorUiState())
    val uiState: StateFlow<SmartPlaylistEditorUiState> = mutableState.asStateFlow()

    private var currentRequest: LoadRequest? = null
    private var previewJob: Job? = null
    private var searchJob: Job? = null
    private var namesJob: Job? = null
    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway) {
        currentRequest = null
        mutableState.value = SmartPlaylistEditorUiState()
    }

    fun load(playlistId: String?, fallbackName: String?) {
        val request = LoadRequest(playlistId, fallbackName)
        if (request == currentRequest && mutableState.value.draft != null) return
        currentRequest = request
        requests.cancelAll()
        mutableState.value = SmartPlaylistEditorUiState(
            playlistId = playlistId,
            name = fallbackName.orEmpty(),
            draft = if (playlistId == null) SmartPlaylistDraft(null, null) else null,
            loading = playlistId != null
        )
        if (playlistId == null) {
            loadLookups()
            schedulePreview()
            return
        }
        requests.launch { isCurrent ->
            try {
                val playlist = breadthGateway.smartPlaylist(playlistId)
                if (!isCurrent()) return@launch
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
                loadLookups()
                schedulePreview()
                ensurePersonNames()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.update { it.copy(loading = false) }
                    requests.unauthorized()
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
        if (mutableState.value.saving) return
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
        if (mutableState.value.saving) return
        val trimmed = query.trim()
        searchJob?.cancel()
        mutableState.update { state ->
            state.copy(
                personQuery = query,
                lookups = state.lookups.copy(
                    personResults = emptyList(),
                    personResultsQuery = "",
                    searchLoading = trimmed.length >= 2,
                    searchError = null
                )
            )
        }

        if (trimmed.length < 2) return
        val failureMessage = context.getString(R.string.smartPlaylists_rulePersonSearchFailed)
        searchJob = requests.launch { isCurrent ->
            val result = searchSmartPlaylistPeople(
                discoveryGateway = discoveryGateway,
                mapper = mapper,
                query = trimmed,
                debounceMillis = SEARCH_DEBOUNCE_MS,
                failureMessage = failureMessage,
                isCurrent = isCurrent
            ) ?: return@launch
            val succeeded = !result.unauthorized && result.errorMessage == null
            val names = result.results.associate { it.id to it.label }
            mutableState.update { state ->
                state.copy(
                    lookups = state.lookups.copy(
                        personResults = result.results,
                        personResultsQuery = if (succeeded) trimmed else "",
                        personNames = state.lookups.personNames + names,
                        searchLoading = false,
                        searchError = result.errorMessage
                    )
                )
            }
            if (result.unauthorized) requests.unauthorized()
        }
    }

    fun retryPreview() = schedulePreview(immediate = true)

    fun save() {
        val state = mutableState.value
        val draft = state.draft ?: return
        val trimmed = state.name.trim()
        if (trimmed.isEmpty() || state.saving) return
        mutableState.update { it.copy(saving = true, saveError = null) }
        requests.launch { isCurrent ->
            val outcome = saveSmartPlaylistDraft(
                breadthGateway = breadthGateway,
                playlistId = state.playlistId,
                draft = draft,
                name = trimmed,
                invalidMessage = context.getString(R.string.smartPlaylists_saveInvalid),
                fallbackMessage = context.getString(R.string.smartPlaylists_saveFailed),
                networkMessage = errorMessages::discoveryMessage
            )
            if (!isCurrent()) return@launch
            when (outcome) {
                SmartPlaylistSaveOutcome.Saved -> {
                    mutableState.update {
                        it.copy(saving = false, saveError = null, saved = true)
                    }
                    changeSignal.notifyChanged()
                }
                SmartPlaylistSaveOutcome.Unauthorized -> {
                    mutableState.update { it.copy(saving = false) }
                    requests.unauthorized()
                }
                is SmartPlaylistSaveOutcome.Failed -> {
                    mutableState.update { it.copy(saving = false, saveError = outcome.message) }
                }
            }
        }
    }

    private fun updateDraft(transform: (SmartPlaylistDraft) -> SmartPlaylistDraft) {
        val state = mutableState.value
        if (state.saving) return
        val current = state.draft ?: return
        val updated = transform(current)
        if (updated == current) return
        mutableState.update {
            it.copy(draft = updated, saveError = null, preview = SmartPlaylistPreviewUi.Idle)
        }
        ensurePersonNames()
        schedulePreview()
    }

    private fun schedulePreview(immediate: Boolean = false) {
        previewJob?.cancel()
        val draft = mutableState.value.draft ?: return
        previewJob = requests.launch { isCurrent ->
            if (!immediate) delay(PREVIEW_DEBOUNCE_MS)
            if (isCurrent()) runPreview(draft, isCurrent)
        }
    }

    private suspend fun runPreview(draft: SmartPlaylistDraft, isCurrent: () -> Boolean) {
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
            if (!isCurrent()) return
            mutableState.update { it.copy(preview = SmartPlaylistPreviewUi.Count(page.total)) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrent()) return
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(preview = SmartPlaylistPreviewUi.Idle) }
                requests.unauthorized()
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

    private fun loadLookups() {
        mutableState.update { state ->
            state.copy(
                lookups = state.lookups.copy(genresLoading = true, librariesLoading = true)
            )
        }
        requests.launch { isCurrent ->
            val result = loadSmartPlaylistEditorLookups(
                breadthGateway = breadthGateway,
                mapper = mapper,
                isCurrent = isCurrent
            ) ?: return@launch
            if (result.unauthorized) {
                requests.unauthorized()
                if (!isCurrent()) return@launch
            }
            mutableState.update { state ->
                state.copy(
                    lookups = state.lookups.copy(
                        genres = result.genreChoices ?: state.lookups.genres,
                        libraries = result.libraryChoices ?: state.lookups.libraries,
                        genresLoading = false,
                        librariesLoading = false
                    )
                )
            }
        }
    }

    private fun ensurePersonNames() {
        val draft = mutableState.value.draft ?: return
        val known = mutableState.value.lookups.personNames
        val missing = draft.personIds().filterNot { known.containsKey(it) }
        namesJob?.cancel()
        if (missing.isEmpty()) return
        namesJob = requests.launch { isCurrent ->
            for (id in missing) {
                if (!isCurrent()) return@launch
                try {
                    val person = breadthGateway.person(id)
                    if (!isCurrent()) return@launch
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
                    if (!isCurrent()) return@launch
                    if (error is MarinerError.Unauthorized) {
                        requests.unauthorized()
                        return@launch
                    }
                }
            }
        }
    }

    private data class LoadRequest(val playlistId: String?, val fallbackName: String?)

    private companion object {
        const val PREVIEW_DEBOUNCE_MS = 300L
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

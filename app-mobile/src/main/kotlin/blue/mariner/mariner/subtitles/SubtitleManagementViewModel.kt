package blue.mariner.mariner.subtitles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.PlaybackGateway
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads tracks, searches providers, previews/downloads and deletes downloaded tracks. */
@HiltViewModel
class SubtitleManagementViewModel @Inject constructor(
    private val playbackGateway: PlaybackGateway,
    private val sessionGateway: SessionGateway,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow(SubtitleManagementUiState())
    val uiState: StateFlow<SubtitleManagementUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentItemId: String? = null
    private var currentTitle: String = ""
    private var started = false
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var previewJob: Job? = null
    private var downloadJob: Job? = null
    private var deleteJob: Job? = null
    private var listGeneration: Long = 0L
    private var searchGeneration: Long = 0L
    private var previewGeneration: Long = 0L
    private var downloadGeneration: Long = 0L
    private var deleteGeneration: Long = 0L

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

    fun load(itemId: String, title: String) {
        if (itemId.isBlank()) return
        if (started && itemId == currentItemId) {
            if (title != currentTitle) {
                currentTitle = title
                mutableState.update { it.copy(title = title) }
            }
            return
        }
        currentItemId = itemId
        currentTitle = title
        started = true
        generation += 1
        cancelJobs()
        mutableState.value = SubtitleManagementUiState(itemId = itemId, title = title)
        loadTracks()
    }

    fun retryTracks() {
        if (currentItemId == null) return
        loadTracks()
    }

    fun search() {
        val itemId = currentItemId ?: return
        val account = observedAccount
        val accountGeneration = generation
        val operation = ++searchGeneration
        searchJob?.cancel()
        closePreviewInternal()
        mutableState.update {
            it.copy(
                search = SubtitleSearchState.Loading,
                downloadError = null,
                downloadSucceeded = false
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val results = playbackGateway.searchSubtitles(itemId)
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        searchGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        search = if (results.isEmpty()) {
                            SubtitleSearchState.Empty
                        } else {
                            SubtitleSearchState.Loaded(results)
                        }
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        searchGeneration
                    )
                ) {
                    handleUnauthorized()
                }
            } catch (error: MarinerError) {
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        searchGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        search = SubtitleSearchState.Error(errorMessages.subtitleMessage(error))
                    )
                }
            }
        }
    }

    fun preview(candidate: PlaybackSubtitleCandidate) {
        val itemId = currentItemId ?: return
        val account = observedAccount
        val accountGeneration = generation
        val operation = ++previewGeneration
        previewJob?.cancel()
        mutableState.update {
            it.copy(
                preview = SubtitlePreviewState.Loading(candidate.key),
                downloadError = null
            )
        }
        previewJob = viewModelScope.launch {
            try {
                val raw = playbackGateway.previewSubtitle(itemId, candidate.toDownloadRequest())
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        previewGeneration
                    )
                ) {
                    return@launch
                }
                val formatted = SubtitlePreviewFormatter.format(raw)
                mutableState.update {
                    it.copy(
                        preview = SubtitlePreviewState.Loaded(
                            candidateKey = candidate.key,
                            text = formatted.text,
                            truncated = formatted.truncated
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        previewGeneration
                    )
                ) {
                    handleUnauthorized()
                }
            } catch (error: MarinerError) {
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        previewGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        preview = SubtitlePreviewState.Error(
                            candidateKey = candidate.key,
                            message = errorMessages.subtitleMessage(error)
                        )
                    )
                }
            }
        }
    }

    fun closePreview() {
        previewGeneration += 1
        previewJob?.cancel()
        previewJob = null
        closePreviewInternal()
    }

    fun download(candidate: PlaybackSubtitleCandidate) {
        val itemId = currentItemId ?: return
        if (mutableState.value.downloadingCandidateKey != null) return
        if (mutableState.value.deletingTrackId != null) return
        val account = observedAccount
        val accountGeneration = generation
        val operation = ++downloadGeneration
        downloadJob?.cancel()
        mutableState.update {
            it.copy(
                downloadingCandidateKey = candidate.key,
                downloadError = null,
                downloadSucceeded = false
            )
        }
        downloadJob = viewModelScope.launch {
            try {
                playbackGateway.downloadSubtitle(itemId, candidate.toDownloadRequest())
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        downloadGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(downloadingCandidateKey = null, downloadSucceeded = true)
                }
                loadTracks()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        downloadGeneration
                    )
                ) {
                    mutableState.update { it.copy(downloadingCandidateKey = null) }
                    handleUnauthorized()
                }
            } catch (error: MarinerError) {
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        downloadGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        downloadingCandidateKey = null,
                        downloadError = errorMessages.subtitleMessage(error)
                    )
                }
            }
        }
    }

    fun requestDelete(track: SubtitleTrackUi) {
        if (!track.downloaded) return
        if (mutableState.value.deletingTrackId != null) return
        mutableState.update {
            it.copy(pendingDeleteTrack = track, deleteError = null)
        }
    }

    fun cancelDelete() {
        if (mutableState.value.deletingTrackId != null) return
        mutableState.update { it.copy(pendingDeleteTrack = null, deleteError = null) }
    }

    fun confirmDelete() {
        val itemId = currentItemId ?: return
        val track = mutableState.value.pendingDeleteTrack ?: return
        if (mutableState.value.deletingTrackId != null) return
        val account = observedAccount
        val accountGeneration = generation
        val operation = ++deleteGeneration
        mutableState.update {
            it.copy(deletingTrackId = track.id, deleteError = null)
        }
        deleteJob?.cancel()
        deleteJob = viewModelScope.launch {
            try {
                playbackGateway.deleteSubtitle(itemId, track.id)
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        deleteGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        deletingTrackId = null,
                        pendingDeleteTrack = null,
                        deleteError = null
                    )
                }
                loadTracks()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        deleteGeneration
                    )
                ) {
                    mutableState.update { it.copy(deletingTrackId = null) }
                    handleUnauthorized()
                }
            } catch (error: MarinerError) {
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        deleteGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        deletingTrackId = null,
                        deleteError = errorMessages.subtitleMessage(error)
                    )
                }
            }
        }
    }

    private fun loadTracks() {
        val itemId = currentItemId ?: return
        val account = observedAccount
        val accountGeneration = generation
        val operation = ++listGeneration
        listJob?.cancel()
        mutableState.update { it.copy(tracks = SubtitleTracksState.Loading) }
        listJob = viewModelScope.launch {
            try {
                val tracks = playbackGateway.subtitles(itemId).map { it.toTrackUi() }
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        listGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update { it.copy(tracks = SubtitleTracksState.Loaded(tracks)) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        listGeneration
                    )
                ) {
                    handleUnauthorized()
                }
            } catch (error: MarinerError) {
                if (!isOperationCurrent(
                        account,
                        accountGeneration,
                        itemId,
                        operation,
                        listGeneration
                    )
                ) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        tracks = SubtitleTracksState.Error(errorMessages.subtitleMessage(error))
                    )
                }
            }
        }
    }

    private fun closePreviewInternal() {
        mutableState.update { it.copy(preview = SubtitlePreviewState.Closed) }
    }

    private fun resetForSessionChange() {
        generation += 1
        currentItemId = null
        currentTitle = ""
        started = false
        cancelJobs()
        mutableState.value = SubtitleManagementUiState()
    }

    private fun cancelJobs() {
        listGeneration += 1
        searchGeneration += 1
        previewGeneration += 1
        downloadGeneration += 1
        deleteGeneration += 1
        listJob?.cancel()
        listJob = null
        searchJob?.cancel()
        searchJob = null
        previewJob?.cancel()
        previewJob = null
        downloadJob?.cancel()
        downloadJob = null
        deleteJob?.cancel()
        deleteJob = null
    }

    private fun isOperationCurrent(
        account: AccountIdentity?,
        accountGeneration: Long,
        itemId: String,
        operation: Long,
        operationGeneration: Long
    ): Boolean {
        if (account == null) return false
        val activeAccount = sessionGateway.session.value?.let(AccountIdentity::from)
        return activeAccount == account &&
            accountGeneration == generation &&
            currentItemId == itemId &&
            operation == operationGeneration
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway already exposes the expiry notice.
        }
    }
}

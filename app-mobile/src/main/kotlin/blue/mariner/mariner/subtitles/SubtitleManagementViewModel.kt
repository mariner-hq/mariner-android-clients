package blue.mariner.mariner.subtitles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.PlaybackGateway
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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

    private enum class Request { Tracks, Search, Preview, Download, Delete }

    private val jobs = mutableMapOf<Request, Job>()
    private var owner = sessionGateway.currentSignOutFence()

    init {
        viewModelScope.launch {
            sessionGateway.signOutFence.collect { account ->
                if (account != owner) {
                    owner = account
                    reset(SubtitleManagementUiState())
                }
            }
        }
    }

    fun load(itemId: String, title: String) {
        if (itemId.isBlank()) return
        if (itemId == uiState.value.itemId) {
            mutableState.update { it.copy(title = title) }
            return
        }
        reset(SubtitleManagementUiState(itemId = itemId, title = title))
        retryTracks()
    }

    fun retryTracks() {
        request(
            Request.Tracks,
            start = { copy(tracks = SubtitleTracksState.Loading) },
            fetch = playbackGateway::subtitles,
            success = { tracks ->
                copy(tracks = SubtitleTracksState.Loaded(tracks.map { it.toTrackUi() }))
            },
            failure = { copy(tracks = SubtitleTracksState.Error(it)) }
        )
    }

    fun search() {
        jobs.remove(Request.Preview)?.cancel()
        request(
            Request.Search,
            start = {
                copy(
                    search = SubtitleSearchState.Loading,
                    preview = SubtitlePreviewState.Closed,
                    downloadError = null,
                    downloadSucceeded = false
                )
            },
            fetch = playbackGateway::searchSubtitles,
            success = { candidates ->
                val results = if (candidates.isEmpty()) {
                    SubtitleSearchState.Empty
                } else {
                    SubtitleSearchState.Loaded(candidates)
                }
                copy(search = results)
            },
            failure = { copy(search = SubtitleSearchState.Error(it)) }
        )
    }

    fun preview(candidate: PlaybackSubtitleCandidate) {
        val key = candidate.key
        request(
            Request.Preview,
            start = { copy(preview = SubtitlePreviewState.Loading(key), downloadError = null) },
            fetch = { playbackGateway.previewSubtitle(it, candidate.toDownloadRequest()) },
            success = { raw ->
                val formatted = SubtitlePreviewFormatter.format(raw)
                copy(
                    preview = SubtitlePreviewState.Loaded(key, formatted.text, formatted.truncated)
                )
            },
            failure = { copy(preview = SubtitlePreviewState.Error(key, it)) }
        )
    }

    fun closePreview() {
        jobs.remove(Request.Preview)?.cancel()
        mutableState.update { it.copy(preview = SubtitlePreviewState.Closed) }
    }

    fun download(candidate: PlaybackSubtitleCandidate) {
        val state = uiState.value
        if (state.downloadingCandidateKey != null || state.deletingTrackId != null) return
        request(
            Request.Download,
            start = {
                copy(
                    downloadingCandidateKey = candidate.key,
                    downloadError = null,
                    downloadSucceeded = false
                )
            },
            fetch = { playbackGateway.downloadSubtitle(it, candidate.toDownloadRequest()) },
            success = { copy(downloadingCandidateKey = null, downloadSucceeded = true) },
            failure = { copy(downloadingCandidateKey = null, downloadError = it) }
        )
    }

    fun requestDelete(track: SubtitleTrackUi) {
        if (!track.downloaded || uiState.value.deletingTrackId != null) return
        mutableState.update { it.copy(pendingDeleteTrack = track, deleteError = null) }
    }

    fun cancelDelete() {
        if (uiState.value.deletingTrackId != null) return
        mutableState.update { it.copy(pendingDeleteTrack = null, deleteError = null) }
    }

    fun confirmDelete() {
        val track = uiState.value.pendingDeleteTrack ?: return
        if (uiState.value.deletingTrackId != null) return
        request(
            Request.Delete,
            start = { copy(deletingTrackId = track.id, deleteError = null) },
            fetch = { playbackGateway.deleteSubtitle(it, track.id) },
            success = {
                copy(deletingTrackId = null, pendingDeleteTrack = null, deleteError = null)
            },
            failure = { copy(deletingTrackId = null, deleteError = it) }
        )
    }

    private fun reset(state: SubtitleManagementUiState) {
        val previous = jobs.values.toList()
        jobs.clear()
        previous.forEach { it.cancel() }
        mutableState.value = state
    }

    // Each operation owns its job until replaced, closed or reset. A gateway can
    // still return after cancellation, so check ownership on both exit paths.
    private fun <T> request(
        kind: Request,
        start: SubtitleManagementUiState.() -> SubtitleManagementUiState,
        fetch: suspend (String) -> T,
        success: SubtitleManagementUiState.(T) -> SubtitleManagementUiState,
        failure: SubtitleManagementUiState.(String) -> SubtitleManagementUiState
    ) {
        val itemId = uiState.value.itemId
        val account = owner ?: return
        if (itemId.isEmpty() || account != sessionGateway.currentSignOutFence()) return
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            fun current() = isActive && account == sessionGateway.currentSignOutFence()
            if (!current()) return@launch
            val result = try {
                fetch(itemId)
            } catch (error: MarinerError) {
                if (!current()) return@launch
                if (error is MarinerError.Unauthorized) {
                    mutableState.update {
                        when (kind) {
                            Request.Download -> it.copy(downloadingCandidateKey = null)
                            Request.Delete -> it.copy(deletingTrackId = null)
                            else -> it
                        }
                    }
                    if (current()) handleUnauthorized()
                } else {
                    val message = errorMessages.subtitleMessage(error)
                    mutableState.update { it.failure(message) }
                }
                return@launch
            }
            if (!current()) return@launch
            mutableState.update { it.success(result) }
            if ((kind == Request.Download || kind == Request.Delete) && current()) retryTracks()
        }
        // Main.immediate observers may start another request during publication.
        jobs.put(kind, job)?.cancel()
        mutableState.update(start)
        job.start()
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

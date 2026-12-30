package blue.mariner.mariner.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineDownloadOptionsOutcome
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineRequestDownloadOutcome
import blue.mariner.mariner.offline.isUnauthorized
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads download options, tracks existing downloads and submits one request. */
@HiltViewModel
class DownloadOptionsViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val downloadsGateway: OfflineDownloadsGateway,
    private val optionsMapper: DownloadOptionsMapper,
    private val contentMapper: DownloadsContentMapper,
    private val errorMessages: MarinerErrorMessages
) : ViewModel() {
    private val mutableState = MutableStateFlow(DownloadOptionsUiState())
    val uiState: StateFlow<DownloadOptionsUiState> = mutableState.asStateFlow()

    private var observedFence: SessionSignOutFence? = null

    private var currentItemId: String? = null
    private var currentTitle: String = ""
    private var started = false
    private var accountGeneration: Long = 0L
    private var requestGeneration: Long = 0L
    private var observeJob: Job? = null
    private var loadJob: Job? = null
    private var submitJob: Job? = null
    private var rowObservedAfterSubmit = false

    private fun isCurrentOwner(operation: Long = accountGeneration): Boolean =
        operation == accountGeneration &&
            observedFence != null &&
            observedFence == sessionGateway.currentSignOutFence()

    init {
        viewModelScope.launch {
            sessionGateway.signOutFence.collect { fence ->
                if (fence != observedFence && fence == sessionGateway.currentSignOutFence()) {
                    observedFence = fence
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(itemId: String, title: String) {
        if (itemId.isBlank()) return
        if (started && itemId == currentItemId && isCurrentOwner()) {
            if (title != currentTitle) {
                currentTitle = title
                mutableState.update { it.copy(title = title) }
            }
            return
        }
        currentItemId = itemId
        currentTitle = title
        started = true
        observedFence = sessionGateway.currentSignOutFence()
        val session = sessionGateway.session.value
        accountGeneration += 1
        val accountOperation = accountGeneration
        observeJob?.cancel()
        observeJob = null
        mutableState.value = DownloadOptionsUiState(
            itemId = itemId,
            title = title,
            checkingCatalogue = true
        )
        if (session == null) return
        startObservation(session, itemId, accountOperation)
        loadOptions(session, itemId, accountOperation)
    }

    fun retry() {
        val itemId = currentItemId ?: return
        val session = sessionGateway.session.value ?: return
        loadOptions(session, itemId, accountGeneration)
    }

    fun selectMode(mode: DownloadMode) {
        val state = mutableState.value
        val loaded = state.displayState as? DownloadOptionsState.Loaded ?: return
        if (state.pendingPurge) return
        if (state.isSubmitting || state.existingLocked || state.queued != null) return
        if (!loaded.options.available(mode, state.existing)) return
        mutableState.value = state.copy(
            state = DownloadOptionsState.Loaded(loaded.options.copy(mode = mode)),
            submitError = null
        )
    }

    fun selectTier(name: String) {
        val state = mutableState.value
        val loaded = state.displayState as? DownloadOptionsState.Loaded ?: return
        if (state.isSubmitting || state.existingLocked || state.queued != null) return
        if (loaded.options.tiers.none { it.name == name }) return
        mutableState.update { current ->
            current.copy(
                state = DownloadOptionsState.Loaded(
                    loaded.options.copy(selectedTierName = name)
                ),
                submitError = null
            )
        }
    }

    fun selectCodec(videoCodec: String) {
        val state = mutableState.value
        val loaded = state.displayState as? DownloadOptionsState.Loaded ?: return
        if (state.isSubmitting || state.existingLocked || state.queued != null) return
        if (loaded.options.codecs.none { it.videoCodec == videoCodec }) return
        mutableState.update { current ->
            current.copy(
                state = DownloadOptionsState.Loaded(
                    loaded.options.copy(selectedCodecVideo = videoCodec)
                ),
                submitError = null
            )
        }
    }

    fun submit() {
        val state = mutableState.value
        if (state.pendingPurge) return
        if (state.isSubmitting || state.existingLocked || state.queued != null) return
        val itemId = currentItemId ?: return
        val loaded = state.displayState as? DownloadOptionsState.Loaded ?: return
        val options = loaded.options
        if (!options.available(options.mode, state.existing)) return
        val session = sessionGateway.session.value ?: return
        val fence = observedFence ?: return
        if (!isCurrentOwner()) return
        submitJob?.cancel()
        mutableState.update { it.copy(isSubmitting = true, submitError = null) }
        val accountOperation = accountGeneration
        val requestOperation = ++requestGeneration
        submitJob = viewModelScope.launch {
            if (!isCurrentOwner(accountOperation)) return@launch
            val outcome = try {
                when (options.mode) {
                    DownloadMode.Original ->
                        downloadsGateway.requestOriginal(session, itemId, state.title)
                    DownloadMode.Prepared -> downloadsGateway.requestDownload(
                        session,
                        itemId,
                        DownloadRequest(
                            tier = options.selectedTierName,
                            videoCodec = options.selectedCodecVideo,
                            subtitleTrackId = null,
                            hdr = false
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                OfflineRequestDownloadOutcome.Failure(OfflineDownloadFailure.Api(error))
            } catch (_: Exception) {
                OfflineRequestDownloadOutcome.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
                )
            }
            if (!isCurrentOwner(accountOperation)) return@launch
            val unauthorized = outcome is OfflineRequestDownloadOutcome.Failure &&
                outcome.failure.isUnauthorized
            if (unauthorized || requestOperation != requestGeneration) {
                mutableState.update { it.copy(isSubmitting = false) }
                if (unauthorized) sessionGateway.expireIfCurrent(fence)
                return@launch
            }
            when (outcome) {
                is OfflineRequestDownloadOutcome.Accepted -> {
                    rowObservedAfterSubmit = false
                    val item = contentMapper.map(outcome.download)
                    mutableState.update {
                        it.copy(
                            isSubmitting = false,
                            submitError = null,
                            queued = item,
                            existing = item
                        )
                    }
                }
                is OfflineRequestDownloadOutcome.Failure -> {
                    mutableState.update {
                        it.copy(
                            isSubmitting = false,
                            submitError = errorMessages.downloadFailureMessage(outcome.failure)
                        )
                    }
                }
            }
        }
    }

    private fun startObservation(session: Session, itemId: String, accountOperation: Long) {
        observeJob = viewModelScope.launch {
            val purge = downloadsGateway.observePendingPurge(session).distinctUntilChanged()
            purge.collectLatest { pending ->
                if (!isCurrentOwner(accountOperation)) return@collectLatest
                if (pending) {
                    // Keep the in-flight request serialized, but retire its UI result even
                    // if cleanup finishes before the gateway returns.
                    if (mutableState.value.isSubmitting) requestGeneration++
                    mutableState.update {
                        it.copy(
                            checkingCatalogue = false,
                            pendingPurge = true,
                            existing = null,
                            queued = null,
                            submitError = null
                        )
                    }
                } else {
                    observeItem(session, itemId, accountOperation)
                }
            }
        }
    }

    private suspend fun observeItem(session: Session, itemId: String, accountOperation: Long) {
        downloadsGateway.observeDownloads(session).collect { rows ->
            if (!isCurrentOwner(accountOperation)) return@collect
            val existing = rows.firstOrNull { it.itemId == itemId }?.let(contentMapper::map)
            if (existing != null) rowObservedAfterSubmit = true
            mutableState.update { current ->
                val queued = when {
                    current.queued == null -> null
                    existing == null -> if (rowObservedAfterSubmit) null else current.queued
                    isLockedDownloadStatus(existing.status) -> existing
                    else -> null
                }
                current.copy(
                    existing = existing,
                    queued = queued,
                    pendingPurge = false,
                    checkingCatalogue = false
                )
            }
        }
    }

    private fun loadOptions(session: Session, itemId: String, accountOperation: Long) {
        val fence = observedFence ?: return
        if (!isCurrentOwner()) return
        val operation = ++requestGeneration
        loadJob?.cancel()
        val current = mutableState.value
        mutableState.value = current.copy(
            itemId = itemId,
            title = currentTitle,
            state = DownloadOptionsState.Loading,
            submitError = null
        )
        loadJob = viewModelScope.launch {
            if (!isCurrentOwner(accountOperation)) return@launch
            val outcome = try {
                downloadsGateway.downloadOptions(session, itemId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                OfflineDownloadOptionsOutcome.Failure(OfflineDownloadFailure.Api(error))
            } catch (_: Exception) {
                OfflineDownloadOptionsOutcome.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
                )
            }
            if (!isCurrentOwner(accountOperation) || operation != requestGeneration) {
                return@launch
            }
            when (outcome) {
                is OfflineDownloadOptionsOutcome.Success -> {
                    mutableState.update {
                        it.copy(
                            state = DownloadOptionsState.Loaded(optionsMapper.map(outcome.options))
                        )
                    }
                }
                is OfflineDownloadOptionsOutcome.Failure -> {
                    val failure = outcome.failure
                    if (failure.isUnauthorized) {
                        sessionGateway.expireIfCurrent(fence)
                    } else {
                        mutableState.update {
                            it.copy(
                                state = DownloadOptionsState.Error(
                                    errorMessages.downloadFailureMessage(failure)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun resetForSessionChange() {
        accountGeneration += 1
        requestGeneration += 1
        observeJob?.cancel()
        observeJob = null
        loadJob?.cancel()
        loadJob = null
        submitJob?.cancel()
        submitJob = null
        currentItemId = null
        currentTitle = ""
        started = false
        rowObservedAfterSubmit = false
        mutableState.value = DownloadOptionsUiState()
    }
}

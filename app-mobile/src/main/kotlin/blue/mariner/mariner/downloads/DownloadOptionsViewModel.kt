package blue.mariner.mariner.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineDownloadOptionsOutcome
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineRequestDownloadOutcome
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

    private var observedAccount: AccountIdentity? = null
    private var currentItemId: String? = null
    private var currentTitle: String = ""
    private var started = false
    private var accountGeneration: Long = 0L
    private var requestGeneration: Long = 0L
    private var observeJob: Job? = null
    private var loadJob: Job? = null
    private var submitJob: Job? = null
    private var rowObservedAfterSubmit = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val identity = session?.let(AccountIdentity::from)
                if (identity != observedAccount) {
                    observedAccount = identity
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
        val session = sessionGateway.session.value
        observedAccount = session?.let(AccountIdentity::from)
        accountGeneration += 1
        val accountOperation = accountGeneration
        observeJob?.cancel()
        observeJob = null
        mutableState.value = DownloadOptionsUiState(itemId = itemId, title = title)
        if (session == null) return
        startObservation(session, itemId, accountOperation)
        loadOptions(session, itemId, accountOperation)
    }

    fun retry() {
        val itemId = currentItemId ?: return
        val session = sessionGateway.session.value ?: return
        loadOptions(session, itemId, accountGeneration)
    }

    fun selectTier(name: String) {
        val state = mutableState.value
        val loaded = state.state as? DownloadOptionsState.Loaded ?: return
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
        val loaded = state.state as? DownloadOptionsState.Loaded ?: return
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
        if (state.isSubmitting || state.existingLocked || state.queued != null) return
        val itemId = currentItemId ?: return
        val loaded = state.state as? DownloadOptionsState.Loaded ?: return
        if (!loaded.options.hasChoices) return
        val session = sessionGateway.session.value ?: return
        submitJob?.cancel()
        mutableState.update { it.copy(isSubmitting = true, submitError = null) }
        val accountOperation = accountGeneration
        val requestOperation = ++requestGeneration
        val request = DownloadRequest(
            tier = loaded.options.selectedTierName,
            videoCodec = loaded.options.selectedCodecVideo,
            subtitleTrackId = null,
            hdr = false
        )
        submitJob = viewModelScope.launch {
            val outcome = try {
                downloadsGateway.requestDownload(session, itemId, request)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                OfflineRequestDownloadOutcome.Failure(OfflineDownloadFailure.Api(error))
            } catch (_: Exception) {
                OfflineRequestDownloadOutcome.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
                )
            }
            if (accountOperation != accountGeneration ||
                itemId != currentItemId ||
                requestOperation != requestGeneration ||
                !accountMatches(session)
            ) {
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
                    val failure = outcome.failure
                    val unauthorized = failure is OfflineDownloadFailure.Api &&
                        failure.error is MarinerError.Unauthorized
                    if (unauthorized) {
                        mutableState.update { it.copy(isSubmitting = false) }
                        handleUnauthorized()
                    } else {
                        mutableState.update {
                            it.copy(
                                isSubmitting = false,
                                submitError = errorMessages.downloadFailureMessage(failure)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startObservation(session: Session, itemId: String, accountOperation: Long) {
        observeJob = viewModelScope.launch {
            downloadsGateway.observeDownloads(session).collect { rows ->
                if (accountOperation != accountGeneration ||
                    itemId != currentItemId ||
                    !accountMatches(session)
                ) {
                    return@collect
                }
                val existing = rows.firstOrNull { it.itemId == itemId }?.let(contentMapper::map)
                if (existing != null) rowObservedAfterSubmit = true
                mutableState.update { current ->
                    val queued = when {
                        current.queued == null -> null
                        existing == null -> if (rowObservedAfterSubmit) null else current.queued
                        isLockedDownloadStatus(existing.status) -> existing
                        else -> null
                    }
                    current.copy(existing = existing, queued = queued)
                }
            }
        }
    }

    private fun loadOptions(session: Session, itemId: String, accountOperation: Long) {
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
            if (accountOperation != accountGeneration ||
                operation != requestGeneration ||
                itemId != currentItemId ||
                !accountMatches(session)
            ) {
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
                    if (failure is OfflineDownloadFailure.Api &&
                        failure.error is MarinerError.Unauthorized
                    ) {
                        handleUnauthorized()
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

    private fun accountMatches(session: Session): Boolean {
        val active = sessionGateway.session.value ?: return false
        return AccountIdentity.from(active) == AccountIdentity.from(session)
    }

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}

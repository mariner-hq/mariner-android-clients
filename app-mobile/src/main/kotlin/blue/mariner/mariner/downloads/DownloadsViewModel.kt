package blue.mariner.mariner.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDeleteDownloadOutcome
import blue.mariner.mariner.offline.OfflineDownloadActionOutcome
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineSyncOutcome
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Observes account-scoped downloads, reconciles with the server and fences actions. */
@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val downloadsGateway: OfflineDownloadsGateway,
    private val contentMapper: DownloadsContentMapper,
    private val errorMessages: MarinerErrorMessages,
    private val refreshTicker: DownloadsRefreshTicker,
    private val invalidations: ViewerInvalidationBus,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = mutableState.asStateFlow()

    private var initialized = false
    private var observedAccount: AccountIdentity? = null
    private var currentSession: Session? = null
    private var accountGeneration: Long = 0L
    private var observeJob: Job? = null
    private var loadJob: Job? = null
    private var pollJob: Job? = null
    private var rows: List<OfflineDownloadEntity> = emptyList()
    private var initialSyncDone = false
    private var foreground = true
    private var pendingPurge = false
    private val viewerRefresh = ViewerTrailingRefresh(
        scope = viewModelScope,
        isBusy = { loadJob?.isActive == true }
    )

    init {
        viewModelScope.launch {
            sessionGateway.session.collect(::onSessionChanged)
        }
        invalidations.observe(
            target = ViewerInvalidationTarget.Downloads,
            scope = viewModelScope,
            refresher = viewerRefresh,
            enabled = { foreground && currentSession != null }
        ) {
            startViewerRefresh()
        }
    }

    fun onForeground() {
        foreground = true
        viewerRefresh.onIdle()
        val session = currentSession ?: return
        loadRemote(session, accountGeneration, isRefresh = true)
        updatePolling(accountGeneration)
    }

    fun onBackground() {
        foreground = false
        viewerRefresh.clearPending()
        stopPolling()
    }

    private fun startViewerRefresh() {
        val session = currentSession ?: return
        loadRemote(session, accountGeneration, isRefresh = true)
    }

    fun refresh() {
        val session = currentSession ?: return
        loadRemote(session, accountGeneration, isRefresh = true)
    }

    fun retry() {
        val session = currentSession ?: return
        loadRemote(session, accountGeneration, isRefresh = false)
    }

    fun cancel(itemId: String) {
        val item = findItem(itemId) ?: return
        if (pendingPurge || item.downloadId.isBlank()) return
        val action = item.cancelAction ?: return
        performAction(itemId) { session ->
            when (action) {
                DownloadCancelAction.ServerPreparation -> mapAction(
                    downloadsGateway.cancelDownload(session, itemId, item.downloadId)
                )
                DownloadCancelAction.LocalTransfer -> mapAction(
                    downloadsGateway.cancelLocalDownload(session, itemId, item.downloadId)
                )
            }
        }
    }

    fun retryItem(itemId: String) {
        val item = findItem(itemId) ?: return
        if (pendingPurge || item.downloadId.isBlank()) return
        val action = item.retryAction ?: return
        performAction(itemId) { session ->
            when (action) {
                DownloadRetryAction.ServerPreparation -> mapAction(
                    downloadsGateway.retryDownload(session, itemId, item.downloadId)
                )
                DownloadRetryAction.LocalTransfer -> mapAction(
                    downloadsGateway.retryLocalDownload(session, itemId, item.downloadId)
                )
            }
        }
    }

    fun requestDelete(itemId: String) {
        if (pendingPurge || itemId in mutableState.value.busyItemIds) return
        val item = findItem(itemId) ?: return
        mutableState.update {
            it.copy(
                actionError = null,
                pendingDelete = DownloadDeleteConfirmation(item.itemId, item.title)
            )
        }
    }

    fun dismissDelete() {
        mutableState.update { it.copy(pendingDelete = null) }
    }

    fun confirmDelete() {
        val pending = mutableState.value.pendingDelete ?: return
        mutableState.update { it.copy(pendingDelete = null) }
        if (pendingPurge) return
        val item = findItem(pending.itemId)
        val downloadId = item?.downloadId?.takeIf { it.isNotBlank() }
        performAction(pending.itemId) { session ->
            when (
                val outcome = downloadsGateway.deleteDownload(
                    session,
                    pending.itemId,
                    downloadId
                )
            ) {
                is OfflineDeleteDownloadOutcome.Success -> ActionOutcome.Success
                is OfflineDeleteDownloadOutcome.Failure -> ActionOutcome.Failure(outcome.failure)
            }
        }
    }

    fun playLocal(itemId: String) {
        val item = findItem(itemId) ?: return
        if (pendingPurge || !item.canPlayLocal) return
        val session = currentSession ?: return
        val operation = accountGeneration
        if (itemId in mutableState.value.busyItemIds) return
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, actionError = null)
        }
        viewModelScope.launch {
            var rejectedLocal = false
            val invalidMessage = try {
                val copy = downloadsGateway.localCopy(session, itemId)
                val now = System.currentTimeMillis()
                when {
                    copy == null ||
                        !copy.file.isFile ||
                        (copy.sizeBytes > 0L && copy.file.length() != copy.sizeBytes) -> {
                        rejectedLocal = true
                        context.getString(R.string.downloads_errorLocalMissing)
                    }
                    copy.expiresAt?.let { it <= now } == true -> {
                        rejectedLocal = true
                        context.getString(R.string.downloads_errorExpired)
                    }
                    else -> null
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError) {
                rejectedLocal = true
                context.getString(R.string.downloads_errorLocalMissing)
            } catch (_: Exception) {
                rejectedLocal = true
                context.getString(R.string.downloads_errorLocalMissing)
            }
            if (rejectedLocal) {
                try {
                    downloadsGateway.restoreLocalCatalogue(session)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // The explicit local-unavailable message below takes precedence.
                }
            }
            if (operation != accountGeneration || !accountMatches(session)) return@launch
            mutableState.update { state ->
                state.copy(
                    busyItemIds = state.busyItemIds - itemId,
                    actionError = invalidMessage,
                    playRequest = if (invalidMessage == null) {
                        DownloadPlayRequest(itemId, item.title)
                    } else {
                        state.playRequest
                    }
                )
            }
        }
    }

    fun consumePlayRequest() {
        mutableState.update { it.copy(playRequest = null) }
    }

    fun clearActionError() {
        mutableState.update { it.copy(actionError = null) }
    }

    private fun onSessionChanged(session: Session?) {
        val identity = session?.let(AccountIdentity::from)
        if (initialized && identity == observedAccount) return
        initialized = true
        observedAccount = identity
        currentSession = session
        accountGeneration += 1
        observeJob?.cancel()
        observeJob = null
        viewerRefresh.clearPending()
        loadJob?.cancel()
        loadJob = null
        stopPolling()
        rows = emptyList()
        initialSyncDone = false
        pendingPurge = false
        if (session == null) {
            mutableState.value = DownloadsUiState()
            return
        }
        val operation = accountGeneration
        mutableState.value = DownloadsUiState(
            content = DownloadsContentState.Loading,
            isRefreshing = true
        )
        observeJob = viewModelScope.launch {
            downloadsGateway.observeDownloads(session).collect { observed ->
                if (operation != accountGeneration || !accountMatches(session)) return@collect
                rows = observed
                publishRows(operation)
            }
        }
        loadRemote(session, operation, isRefresh = false)
    }

    private fun loadRemote(
        session: Session,
        operation: Long,
        isRefresh: Boolean,
        silent: Boolean = false
    ) {
        if (loadJob?.isActive == true) return
        if (!silent) {
            mutableState.update { state ->
                state.copy(isRefreshing = true, refreshError = null, actionError = null)
            }
        }
        val job = viewModelScope.launch {
            var failure: OfflineDownloadFailure? = null
            var pending = pendingPurge
            var pendingKnown = false
            try {
                val wasPending = pendingPurge
                if (wasPending) downloadsGateway.retryPendingDeletions(session)
                val restored = downloadsGateway.restoreLocalCatalogue(session)
                pending = restored.pendingPurge || downloadsGateway.pendingPurge(session)
                pendingKnown = true
                if (pending && wasPending) {
                    downloadsGateway.retryPendingDeletions(session)
                    val retried = downloadsGateway.restoreLocalCatalogue(session)
                    pending = retried.pendingPurge || downloadsGateway.pendingPurge(session)
                }
                if (!pending) {
                    when (val outcome = downloadsGateway.syncServerDownloads(session)) {
                        is OfflineSyncOutcome.Success -> Unit
                        is OfflineSyncOutcome.Failure -> failure = outcome.failure
                    }
                    pending = downloadsGateway.pendingPurge(session)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                failure = OfflineDownloadFailure.Api(error)
            } catch (_: Exception) {
                failure = OfflineDownloadFailure.Local(
                    OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE
                )
            }
            if (operation != accountGeneration || !accountMatches(session)) return@launch
            initialSyncDone = true
            if (pendingKnown) pendingPurge = pending
            val apiFailure = failure as? OfflineDownloadFailure.Api
            if (apiFailure?.error is MarinerError.Unauthorized) {
                handleUnauthorized()
                return@launch
            }
            val message = failure?.let(errorMessages::downloadFailureMessage)
            val items = rows.map(contentMapper::map)
            mutableState.update { state ->
                if (pendingPurge) {
                    state.copy(
                        content = DownloadsContentState.PendingDeletion,
                        isRefreshing = false,
                        refreshError = null,
                        pendingDelete = null
                    )
                } else {
                    val content = when {
                        items.isNotEmpty() -> DownloadsContentState.Loaded(items)
                        message != null && !isRefresh && !silent ->
                            DownloadsContentState.Error(message)
                        else -> DownloadsContentState.Empty
                    }
                    state.copy(
                        content = content,
                        isRefreshing = if (silent) state.isRefreshing else false,
                        refreshError = when {
                            silent -> state.refreshError
                            items.isNotEmpty() -> message
                            else -> null
                        }
                    )
                }
            }
            updatePolling(operation)
        }
        loadJob = job
        job.invokeOnCompletion { viewerRefresh.onIdle() }
    }

    private fun publishRows(operation: Long) {
        if (operation != accountGeneration) return
        if (pendingPurge) {
            stopPolling()
            return
        }
        val items = rows.map(contentMapper::map)
        mutableState.update { state ->
            if (state.content == DownloadsContentState.PendingDeletion) return@update state
            val content = when {
                items.isNotEmpty() -> DownloadsContentState.Loaded(items)
                !initialSyncDone -> DownloadsContentState.Loading
                else -> DownloadsContentState.Empty
            }
            state.copy(content = content)
        }
        updatePolling(operation)
    }

    private fun updatePolling(operation: Long) {
        val session = currentSession
        val active = rows.any(::isActivePreparation)
        val pendingDeletion = mutableState.value.content == DownloadsContentState.PendingDeletion
        if (!foreground || pendingPurge || session == null || !active || pendingDeletion) {
            stopPolling()
            return
        }
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            try {
                refreshTicker.ticks().collect {
                    if (operation != accountGeneration ||
                        !foreground ||
                        pendingPurge ||
                        !accountMatches(session)
                    ) {
                        return@collect
                    }
                    if (!rows.any(::isActivePreparation)) {
                        stopPolling()
                        return@collect
                    }
                    loadRemote(session, operation, isRefresh = false, silent = true)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            }
        }
    }

    private fun isActivePreparation(entity: OfflineDownloadEntity): Boolean {
        if (entity.serverStatus !in DownloadsActiveStatuses.serverStatuses) return false
        return contentMapper.statusOf(entity) in DownloadsActiveStatuses.preparationStatuses
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun performAction(itemId: String, block: suspend (Session) -> ActionOutcome) {
        val session = currentSession ?: return
        if (pendingPurge || itemId in mutableState.value.busyItemIds) return
        val operation = accountGeneration
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, actionError = null)
        }
        viewModelScope.launch {
            val outcome = try {
                block(session)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                ActionOutcome.Failure(OfflineDownloadFailure.Api(error))
            } catch (_: Exception) {
                ActionOutcome.Failure(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
                )
            }
            if (operation != accountGeneration || !accountMatches(session)) return@launch
            mutableState.update { state ->
                state.copy(busyItemIds = state.busyItemIds - itemId)
            }
            when (outcome) {
                ActionOutcome.Success -> Unit
                is ActionOutcome.Failure -> {
                    val failure = outcome.failure
                    val unauthorized = failure is OfflineDownloadFailure.Api &&
                        failure.error is MarinerError.Unauthorized
                    if (unauthorized) {
                        handleUnauthorized()
                    } else {
                        mutableState.update {
                            it.copy(actionError = errorMessages.downloadFailureMessage(failure))
                        }
                    }
                }
            }
        }
    }

    private fun findItem(itemId: String): DownloadItemUi? =
        (mutableState.value.content as? DownloadsContentState.Loaded)
            ?.items
            ?.firstOrNull { it.itemId == itemId }

    private fun mapAction(outcome: OfflineDownloadActionOutcome): ActionOutcome = when (outcome) {
        is OfflineDownloadActionOutcome.Success -> ActionOutcome.Success
        is OfflineDownloadActionOutcome.Failure -> ActionOutcome.Failure(outcome.failure)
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

    override fun onCleared() {
        stopPolling()
    }

    private sealed interface ActionOutcome {
        data object Success : ActionOutcome

        data class Failure(val failure: OfflineDownloadFailure) : ActionOutcome
    }
}

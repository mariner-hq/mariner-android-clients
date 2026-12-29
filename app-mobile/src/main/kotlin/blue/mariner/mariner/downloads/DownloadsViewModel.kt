package blue.mariner.mariner.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadsGateway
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

    private val requests = DownloadsRequests(downloadsGateway)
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
            refresh()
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
        performAction(itemId) { requests.cancel(it, item, action) }
    }

    fun retryItem(itemId: String) {
        val item = findItem(itemId) ?: return
        if (pendingPurge || item.downloadId.isBlank()) return
        val action = item.retryAction ?: return
        performAction(itemId) { requests.retry(it, item, action) }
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
        performAction(pending.itemId) { requests.delete(it, pending.itemId, downloadId) }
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
            val invalidMessage =
                requests.localPlaybackError(session, itemId)?.let(context::getString)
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
            val (pending, failure) = requests.refresh(session, pendingPurge)
            if (operation != accountGeneration || !accountMatches(session)) return@launch
            initialSyncDone = true
            pendingPurge = pending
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

    private fun performAction(itemId: String, block: suspend (Session) -> OfflineDownloadFailure?) {
        val session = currentSession ?: return
        if (pendingPurge || itemId in mutableState.value.busyItemIds) return
        val operation = accountGeneration
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, actionError = null)
        }
        viewModelScope.launch {
            val failure = block(session)
            if (operation != accountGeneration || !accountMatches(session)) return@launch
            mutableState.update { state ->
                state.copy(busyItemIds = state.busyItemIds - itemId)
            }
            if (failure == null) return@launch
            if (failure is OfflineDownloadFailure.Api &&
                failure.error is MarinerError.Unauthorized
            ) {
                handleUnauthorized()
            } else {
                mutableState.update {
                    it.copy(actionError = errorMessages.downloadFailureMessage(failure))
                }
            }
        }
    }

    private fun findItem(itemId: String): DownloadItemUi? =
        (mutableState.value.content as? DownloadsContentState.Loaded)
            ?.items
            ?.firstOrNull { it.itemId == itemId }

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
}

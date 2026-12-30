package blue.mariner.mariner.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.isUnauthorized
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private val clock: DownloadsClock,
    private val invalidations: ViewerInvalidationBus,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = mutableState.asStateFlow()

    private val requests = DownloadsRequests(downloadsGateway, clock)
    private var initialized = false
    private var observedFence: SessionSignOutFence? = null

    private var currentSession: Session? = null
    private var accountGeneration: Long = 0L
    private var observeJob: Job? = null
    private var loadJob: Job? = null
    private var pollJob: Job? = null
    private var expiryJob: Job? = null
    private var rows: List<OfflineDownloadEntity> = emptyList()
    private var initialSyncDone = false
    private var foreground = true
    private var pendingPurge = false
    private val revision = invalidations.revision(ViewerInvalidationTarget.Downloads)
    private var requestedRevision = revision.value
    private val viewerRefresh = ViewerTrailingRefresh(
        scope = viewModelScope,
        isBusy = { loadJob?.isActive == true }
    )

    private fun isCurrentOwner(operation: Long = accountGeneration): Boolean =
        operation == accountGeneration &&
            observedFence != null &&
            observedFence == sessionGateway.currentSignOutFence()

    init {
        viewModelScope.launch {
            sessionGateway.signOutFence.collect(::onSessionChanged)
        }
        invalidations.observe(
            target = ViewerInvalidationTarget.Downloads,
            scope = viewModelScope,
            refresher = viewerRefresh,
            enabled = {
                foreground && currentSession != null && revision.value != requestedRevision
            }
        ) {
            refresh()
        }
    }

    fun onForeground() {
        if (foreground) return
        foreground = true
        if (currentSession == null) return
        publishRows(accountGeneration)
        viewerRefresh.request { refresh() }
    }

    fun onBackground() {
        foreground = false
        expiryJob?.cancel()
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
        if (!isCurrentOwner() || pendingPurge || itemId in mutableState.value.busyItemIds) return
        val item = findItem(itemId) ?: return
        mutableState.update {
            it.copy(
                actionError = null,
                pendingDelete = DownloadDeleteConfirmation(
                    item.itemId,
                    item.title,
                    item.downloadId,
                    item.isOriginal
                )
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
        val item = findItem(pending.itemId) ?: return
        if (item.downloadId != pending.downloadId || item.isOriginal != pending.isOriginal) return
        val downloadId = item.downloadId.takeIf { it.isNotBlank() }
        performAction(pending.itemId) { requests.delete(it, pending.itemId, downloadId) }
    }

    fun playLocal(itemId: String) {
        val item = findItem(itemId) ?: return
        if (pendingPurge || (!item.canPlayLocal && item.status != DownloadStatus.Expired)) return
        val row = rows.firstOrNull { it.itemId == itemId && it.downloadId == item.downloadId }
            ?: return
        val session = currentSession ?: return
        val operation = accountGeneration
        if (itemId in mutableState.value.busyItemIds) return
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, actionError = null)
        }
        viewModelScope.launch {
            if (!isCurrentOwner(operation)) return@launch
            val invalidMessage =
                requests.localPlaybackError(session, row)?.let(context::getString)
            if (!isCurrentOwner(operation)) return@launch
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

    private fun onSessionChanged(fence: SessionSignOutFence?) {
        if (initialized && fence == observedFence) return
        if (fence != sessionGateway.currentSignOutFence()) return
        initialized = true
        observedFence = fence
        val session = sessionGateway.session.value
        currentSession = session
        accountGeneration += 1
        expiryJob?.cancel()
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
        loadRemote(session, operation, isRefresh = false)
    }

    // A repeat login can still see the previous catalogue until local cleanup finishes.
    private fun observeCatalogue(session: Session, operation: Long) {
        if (observeJob != null) return
        observeJob = viewModelScope.launch {
            downloadsGateway.observeDownloads(session).collect { observed ->
                if (!isCurrentOwner(operation)) return@collect
                rows = observed
                publishRows(operation)
            }
        }
    }

    private fun loadRemote(
        session: Session,
        operation: Long,
        isRefresh: Boolean,
        silent: Boolean = false
    ) {
        val fence = observedFence ?: return
        if (loadJob?.isActive == true || !isCurrentOwner()) return
        requestedRevision = revision.value
        if (!silent) {
            mutableState.update { state ->
                state.copy(isRefreshing = true, refreshError = null, actionError = null)
            }
        }
        val job = viewModelScope.launch {
            val (pending, failure) = requests.refresh(
                session,
                pendingPurge,
                onCatalogueReady = { observeCatalogue(session, operation) },
                isCurrent = { isCurrentOwner(operation) }
            )
            if (!isCurrentOwner(operation)) return@launch
            initialSyncDone = true
            pendingPurge = pending
            if (failure.isUnauthorized) {
                sessionGateway.expireIfCurrent(fence)
                return@launch
            }
            val message = failure?.let(errorMessages::downloadFailureMessage)
            if (pending) {
                observeJob?.cancel()
                observeJob = null
                rows = emptyList()
            }
            val items = mapRows(operation)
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
        if (!isCurrentOwner(operation)) return
        if (pendingPurge) {
            stopPolling()
            return
        }
        val items = mapRows(operation)
        mutableState.update { state ->
            if (state.content == DownloadsContentState.PendingDeletion) return@update state
            val content = when {
                items.isNotEmpty() -> DownloadsContentState.Loaded(items)
                !initialSyncDone -> DownloadsContentState.Loading
                state.content is DownloadsContentState.Error -> state.content
                else -> DownloadsContentState.Empty
            }
            state.copy(content = content)
        }
        updatePolling(operation)
    }

    private fun mapRows(operation: Long): List<DownloadItemUi> {
        expiryJob?.cancel()
        val now = clock.nowMillis()
        val items = rows.map { contentMapper.map(it, now) }
        if (!foreground || pendingPurge) return items
        val deadline = rows.indices.minOfOrNull { index ->
            when (items[index].status) {
                DownloadStatus.Expired, DownloadStatus.Deleting -> Long.MAX_VALUE
                else -> rows[index].expiresAt ?: Long.MAX_VALUE
            }
        }
        if (deadline != null && deadline != Long.MAX_VALUE) {
            expiryJob = viewModelScope.launch {
                delay((deadline - clock.nowMillis()).coerceAtLeast(1L))
                if (foreground) publishRows(operation)
            }
        }
        return items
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
                if (!isCurrentOwner(operation) || !foreground || pendingPurge) {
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
        if (entity.isOriginal) return false
        if (entity.serverStatus !in DownloadsActiveStatuses.serverStatuses) return false
        val status = contentMapper.statusOf(entity, clock.nowMillis())
        return status in DownloadsActiveStatuses.preparationStatuses
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun performAction(itemId: String, block: suspend (Session) -> OfflineDownloadFailure?) {
        val session = currentSession ?: return
        val fence = observedFence ?: return
        if (!isCurrentOwner() || pendingPurge || itemId in mutableState.value.busyItemIds) return
        val operation = accountGeneration
        mutableState.update {
            it.copy(busyItemIds = it.busyItemIds + itemId, actionError = null)
        }
        viewModelScope.launch {
            if (!isCurrentOwner(operation)) return@launch
            val failure = block(session)
            if (!isCurrentOwner(operation)) return@launch
            mutableState.update { state ->
                state.copy(busyItemIds = state.busyItemIds - itemId)
            }
            if (failure == null) return@launch
            if (failure.isUnauthorized) {
                sessionGateway.expireIfCurrent(fence)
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

    override fun onCleared() {
        stopPolling()
    }
}

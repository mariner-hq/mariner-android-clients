package blue.mariner.mariner.tv.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.expireSession
import blue.mariner.mariner.tv.theme.shouldShowTvRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Loading, loaded or error state for TV item detail. */
sealed interface TvItemDetailState {
    data object Loading : TvItemDetailState

    data class Loaded(val detail: TvItemDetailUi) : TvItemDetailState

    data class Error(val message: String) : TvItemDetailState
}

/** Loads TV item detail with request and session fencing. */
@HiltViewModel
class TvItemDetailViewModel @Inject constructor(
    private val gateway: TvGateway,
    private val sessionGateway: SessionGateway,
    mapper: TvDiscoveryMapper,
    private val errorMessages: TvErrorMessages,
    private val playback: TvPlaybackChanges = TvPlaybackChanges()
) : ViewModel() {
    private var observed = playback.changes.value
    private var publishing = false
    private val watchedRequests = Mutex()
    private val loader = TvDetailLoader<TvItemDetailState>(
        scope = viewModelScope,
        session = sessionGateway,
        messages = errorMessages,
        loading = TvItemDetailState.Loading,
        error = TvItemDetailState::Error,
        fetch = { id ->
            val detail = gateway.item(id)
            if (detail.id != id) {
                null
            } else {
                val ratings = shouldShowTvRatingText(sessionGateway.session.value?.profileKind)
                val watched = detail.tvWatched(sessionGateway.currentSignOutFence())
                TvItemDetailState.Loaded(mapper.itemDetail(detail, ratings).copy(watched = watched))
            }
        },
        onLoaded = ::refreshIfChanged
    )
    val uiState = loader.uiState

    init {
        viewModelScope.launch {
            // v0.6 has no watched SSE event. One subscription belongs to combine itself;
            // the lifecycle-aware route enables at most four extra GETs per minute.
            combine(loader.subscriptionCount, uiState) { count, state ->
                val detail = (state as? TvItemDetailState.Loaded)?.detail
                detail?.id?.takeIf { count > 1 && detail.watched?.busy == false }
            }.distinctUntilChanged().collectLatest { id ->
                if (id == null) return@collectLatest
                var interval = WATCHED_INTERVAL
                while (isActive) {
                    delay(interval)
                    interval = if (pollWatched(id)) {
                        WATCHED_INTERVAL
                    } else {
                        (interval * 2).coerceAtMost(120_000L)
                    }
                }
            }
        }
        viewModelScope.launch {
            playback.changes.collect { refreshIfChanged() }
        }
    }

    private suspend fun pollWatched(id: String): Boolean = watchedRequests.withLock {
        val loaded = uiState.value as? TvItemDetailState.Loaded ?: return false
        val current = loaded.detail.watched ?: return false
        if (loaded.detail.id != id || current.busy) return false
        val context = currentCoroutineContext()
        fun active() = context.isActive &&
            uiState.value === loaded &&
            sessionGateway.currentSignOutFence() == current.owner
        val next = try {
            gateway.changeWatched(id, current, null, ::active)
        } catch (error: MarinerError) {
            if (!active()) return false
            if (error is MarinerError.Unauthorized) {
                loader.publishIfCurrent(loaded, TvItemDetailState.Loading)
                viewModelScope.launch { sessionGateway.expireSession(current.owner) }
            } else if (error is MarinerError.Server && error.statusCode in setOf(403, 404)) {
                val failed = TvItemDetailState.Error(errorMessages.sessionMessage(error))
                loader.publishIfCurrent(loaded, failed)
            }
            return false
        }
        if (!active() || next == null) return false
        if (next.snapshot.revision > current.snapshot.revision) {
            val updated = loaded.detail.copy(watched = next)
            loader.publishIfCurrent(loaded, loaded.copy(detail = updated))
        }
        true
    }

    fun load(itemId: String) {
        if ((uiState.value as? TvItemDetailState.Loaded)?.detail?.id != itemId) {
            observed = playback.changes.value
        }
        loader.load(itemId, failed = uiState.value is TvItemDetailState.Error)
    }

    private fun refreshIfChanged() {
        val change = playback.changes.value ?: return
        if (publishing || change === observed) return
        val detail = (uiState.value as? TvItemDetailState.Loaded)?.detail ?: return
        val current = detail.watched ?: return
        if (current.busy || change.account != current.owner) return
        observed = change
        update(detail, current.copy(needsRead = true), null)
    }

    fun changeWatched(displayed: TvWatchedState) {
        val detail = (uiState.value as? TvItemDetailState.Loaded)?.detail ?: return
        if (displayed !== detail.watched || displayed.busy) return
        val latest = playback.changes.value
        if (latest !== observed && latest?.account == displayed.owner) {
            refreshIfChanged()
            return
        }
        val command = if (displayed.needsRead) displayed.uncertain else displayed.command()
        update(detail, displayed, command)
    }

    private fun update(
        detail: TvItemDetailUi,
        current: TvWatchedState,
        command: PlaybackSyncRequest?
    ) {
        val owner = current.owner
        if (sessionGateway.currentSignOutFence() != owner) return
        fun loaded(value: TvWatchedState) = TvItemDetailState.Loaded(detail.copy(watched = value))
        loader.replace(
            pending = loaded(current.copy(busy = true, failed = false)),
            failure = {
                loaded(current.copy(failed = true, needsRead = true, uncertain = command))
            },
            fetch = { id ->
                val context = currentCoroutineContext()
                watchedRequests.withLock {
                    gateway.changeWatched(id, current, command) {
                        context.isActive && sessionGateway.currentSignOutFence() == owner
                    }?.let(::loaded)
                }
            },
            afterLoad = {
                val result = (uiState.value as? TvItemDetailState.Loaded)?.detail?.watched
                if (command != null &&
                    result != null &&
                    result.snapshot.revision > current.snapshot.revision
                ) {
                    publishing = true
                    playback.publish(owner)
                    observed = playback.changes.value
                    publishing = false
                }
                refreshIfChanged()
            }
        )
    }

    fun retry() = loader.retry()
}

private const val WATCHED_INTERVAL = 15_000L

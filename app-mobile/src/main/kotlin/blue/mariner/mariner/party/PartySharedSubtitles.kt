package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.party.PartyBurnRequestTracker
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyControlRules
import blue.mariner.mariner.core.playback.party.PartySharedSubtitles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Discovery and burn-in state for shared party subtitles. */
enum class PartySubtitleDiscoveryPhase {
    Idle,
    Loading,
    Loaded,
    Failed
}

data class PartySharedSubtitleUiState(
    val phase: PartySubtitleDiscoveryPhase = PartySubtitleDiscoveryPhase.Idle,
    val burnableTracks: List<PlaybackSubtitleTrack> = emptyList(),
    val sharedTrackId: String? = null,
    val effectiveTrackId: String? = null,
    val isUpdating: Boolean = false,
    val requestFailed: Boolean = false
)

/**
 * Owns background shared subtitle discovery and the burn-in request tracker.
 * Only verified burnable image tracks for the current item are ever sent;
 * the server confirms a change through the re-minted session's
 * `subtitle_track_id`, or the request expires after [timing] burn timeout.
 */
class PartySharedSubtitleController(
    private val gateway: PartyGateway,
    private val sleeper: PartySleeper,
    private val timing: PartyTiming,
    private val scope: CoroutineScope,
    private val onChanged: (PartySharedSubtitleUiState) -> Unit,
    private val onUnauthorized: () -> Unit,
    private val sendControl: suspend (PartyControlAction) -> Boolean
) {
    private val tracker = PartyBurnRequestTracker()
    private var phase = PartySubtitleDiscoveryPhase.Idle
    private var tracks: List<PlaybackSubtitleTrack> = emptyList()
    private var itemId: String = ""
    private var sharedTrackId: String? = null
    private var requestFailed = false
    private var discoveryGeneration: Long = 0L
    private var discoveryJob: Job? = null
    private var timeoutJob: Job? = null
    private var disposed = false

    fun discover(newItemId: String) {
        if (disposed || newItemId.isBlank()) return
        itemId = newItemId
        val generation = ++discoveryGeneration
        discoveryJob?.cancel()
        phase = PartySubtitleDiscoveryPhase.Loading
        tracks = emptyList()
        publish()
        discoveryJob = scope.launch {
            try {
                val found = gateway.subtitles(newItemId)
                if (disposed ||
                    generation != discoveryGeneration ||
                    itemId != newItemId
                ) {
                    return@launch
                }
                tracks = PartySharedSubtitles.burnableTracks(found, newItemId)
                phase = PartySubtitleDiscoveryPhase.Loaded
                publish()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (disposed || generation != discoveryGeneration || itemId != newItemId) {
                    return@launch
                }
                phase = PartySubtitleDiscoveryPhase.Failed
                publish()
                if (error is MarinerError.Unauthorized) onUnauthorized()
            }
        }
    }

    fun retry() {
        if (itemId.isNotBlank()) discover(itemId)
    }

    fun onBackground() {
        discoveryJob?.cancel()
        discoveryJob = null
        timeoutJob?.cancel()
        timeoutJob = null
        if (phase == PartySubtitleDiscoveryPhase.Loading) {
            phase = PartySubtitleDiscoveryPhase.Idle
            publish()
        }
        if (tracker.isPending) {
            tracker.fail()
            requestFailed = false
            publish()
        }
    }

    fun onForeground(newItemId: String) {
        if (disposed || newItemId.isBlank()) return
        if (itemId != newItemId || phase == PartySubtitleDiscoveryPhase.Idle) {
            discover(newItemId)
        }
    }

    fun observeSharedTrack(trackId: String?) {
        sharedTrackId = trackId
        if (tracker.observe(trackId)) {
            timeoutJob?.cancel()
            timeoutJob = null
            requestFailed = false
        }
        publish()
    }

    suspend fun selectTrack(trackId: String, durationSeconds: Double) {
        if (disposed || !PartySharedSubtitles.contains(trackId, tracks, itemId)) return
        if (!tracker.shouldSendSelect(trackId, sharedTrackId)) return
        requestSharedBurn(trackId, durationSeconds)
    }

    suspend fun clear(durationSeconds: Double) {
        if (disposed || !tracker.shouldSendClear(sharedTrackId)) return
        requestSharedBurn(null, durationSeconds)
    }

    fun dispose() {
        disposed = true
        discoveryGeneration += 1
        discoveryJob?.cancel()
        discoveryJob = null
        timeoutJob?.cancel()
        timeoutJob = null
    }

    private suspend fun requestSharedBurn(trackId: String?, durationSeconds: Double) {
        tracker.begin(trackId)
        val expected = tracker.pending ?: return
        requestFailed = false
        scheduleTimeout(expected)
        publish()
        val normalized = PartyControlRules.normalized(
            PartyControlAction.SetSubtitle(trackId),
            durationSeconds
        )
        val sent = if (normalized == null) false else sendControl(normalized)
        if (sent) return
        if (tracker.pending == expected) {
            tracker.fail()
            timeoutJob?.cancel()
            timeoutJob = null
            if (!disposed) {
                requestFailed = true
                publish()
            }
        }
    }

    private fun scheduleTimeout(expected: PartyBurnRequestTracker.Pending) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            sleeper.sleep(timing.burnTimeoutMs)
            if (disposed || tracker.pending != expected) return@launch
            tracker.expire(expected)
            timeoutJob = null
            publish()
        }
    }

    private fun publish() {
        if (disposed) return
        val effective = when (val pending = tracker.pending) {
            is PartyBurnRequestTracker.Pending.Select -> pending.trackId
            PartyBurnRequestTracker.Pending.Clear -> null
            null -> sharedTrackId
        }
        onChanged(
            PartySharedSubtitleUiState(
                phase = phase,
                burnableTracks = tracks,
                sharedTrackId = sharedTrackId,
                effectiveTrackId = effective,
                isUpdating = tracker.isPending,
                requestFailed = requestFailed
            )
        )
    }
}

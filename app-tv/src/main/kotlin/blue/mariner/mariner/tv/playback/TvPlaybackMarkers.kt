package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMarkerPolling
import blue.mariner.mariner.core.playback.PlaybackMarkerTimes
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.gateway.TvGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Item-scoped: replacing an HLS reader or audio track keeps the same analysis budget. */
internal class TvPlaybackMarkers(
    private val gateway: TvGateway,
    private val scope: CoroutineScope,
    private val current: (SessionSignOutFence) -> Boolean,
    private val unauthorized: (SessionSignOutFence) -> Unit,
    private val changed: () -> Unit
) {
    private val ready = MutableStateFlow(false)
    private var job: Job? = null
    private var response: PlaybackMarkersResponse? = null
    private var suppressed: PlaybackMarker? = null

    fun clear() {
        ready.value = false
        response = null
        suppressed = null
        val previous = job
        job = null
        previous?.cancel()
    }

    fun start(itemId: String, account: SessionSignOutFence?) {
        if (account == null) return
        job = scope.launch {
            try {
                PlaybackMarkerPolling.collect(
                    ready,
                    isCurrent = { current(account) },
                    fetch = { gateway.markers(itemId) }
                ) {
                    response = it.reuseUnchangedMarkers(response)
                    changed()
                }
            } catch (error: MarinerError) {
                if (!isActive || !current(account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    unauthorized(account)
                } else {
                    // Disabled, unsupported or unavailable markers never interrupt playback.
                    response = null
                    changed()
                }
            }
        }
    }

    fun setReady(value: Boolean) {
        ready.value = value
    }

    fun snapshot(positionMs: Long, durationMs: Long): TvMarkerState {
        val data = response ?: return TvMarkerState()
        val chapters = data.chapters
        val skip = data.skipAt(positionMs, durationMs)
        if (skip != suppressed) suppressed = null
        return TvMarkerState(
            chapters,
            data.activeChapterIndex(positionMs / 1000.0),
            skip?.takeUnless { it == suppressed }
        )
    }

    /** Recheck the live position and response, including taps queued before a replacement. */
    fun target(marker: PlaybackMarker, positionMs: Long, durationMs: Long): Long? {
        val data = response ?: return null
        if (marker.isChapter) {
            if (data.chapters.none { it === marker }) return null
            return marker.targetMs(durationMs)
        }
        if (marker == suppressed || data.skipAt(positionMs, durationMs) !== marker) return null
        suppressed = marker
        return marker.targetMs(durationMs)
    }
}

// StateFlow can conflate an equal snapshot while polling adds unrelated markers.
// Keep existing action identities within this item only, so visible buttons stay valid.
private fun PlaybackMarkersResponse.reuseUnchangedMarkers(
    previous: PlaybackMarkersResponse?
): PlaybackMarkersResponse {
    if (previous == null || previous.markers.isEmpty()) return this
    if (previous.markers == markers) return previous
    val existing = previous.markers.associateBy { it }
    return copy(markers = markers.map { existing[it] ?: it })
}

data class TvMarkerState(
    val chapters: List<PlaybackMarker> = emptyList(),
    val currentChapter: Int = -1,
    val skip: PlaybackMarker? = null
)

// v0.6.0 web use-skip-marker: the first valid layer wins per kind, credits first.
private fun PlaybackMarkersResponse.skipAt(positionMs: Long, durationMs: Long): PlaybackMarker? {
    if (durationMs <= 0L || positionMs < 0L) return null
    fun candidate(kind: PlaybackMarkerKind, leadMs: Long): PlaybackMarker? {
        val marker = orderedMarkers.firstOrNull {
            it.kind == kind &&
                it.isSkippable &&
                PlaybackMarkerTimes(it.startSeconds, it.endSeconds ?: return@firstOrNull false)
                    .isValid(durationMs / 1000.0)
        } ?: return null
        val end = (marker.endSeconds ?: return null) * 1000
        return marker.takeIf {
            positionMs >= it.startSeconds * 1000 - leadMs &&
                positionMs < end &&
                positionMs < it.targetMs(durationMs)
        }
    }
    return candidate(PlaybackMarkerKind.Credits, 30_000L)
        ?: candidate(PlaybackMarkerKind.Intro, 5_000L)
}

internal fun PlaybackMarker.targetMs(durationMs: Long): Long {
    if (isChapter) return (startSeconds * 1000).toLong()
    val end = ((endSeconds ?: return 0L) * 1000).toLong()
    return if (kind == PlaybackMarkerKind.Credits && end >= durationMs - 2_000L) {
        durationMs - 500L
    } else {
        end.coerceAtMost(durationMs)
    }
}

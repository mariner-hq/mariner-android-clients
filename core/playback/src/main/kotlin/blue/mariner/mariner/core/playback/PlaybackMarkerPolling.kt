package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MarkersResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

fun MarkersResponse.toPlaybackMarkersResponse() = PlaybackMarkersResponse(
    markers = markers.mapNotNull { dto ->
        if (dto.id.isBlank()) return@mapNotNull null
        PlaybackMarker(
            id = dto.id,
            kind = PlaybackMarkerKind.fromWire(dto.kind) ?: return@mapNotNull null,
            startSeconds = dto.startSeconds,
            endSeconds = dto.endSeconds,
            title = dto.title,
            source = PlaybackMarkerSource.fromWire(dto.source) ?: return@mapNotNull null,
            confidence = dto.confidence
        )
    },
    analysisStatus = PlaybackMarkerAnalysisState.fromWire(analysisStatus)
)

/** Deliver partial results immediately; only pending analysis warrants another read. */
object PlaybackMarkerPolling {
    const val INTERVAL_MS = 5_000L
    const val MAX_POLLS = 12

    suspend fun collect(
        foreground: StateFlow<Boolean>,
        isCurrent: () -> Boolean,
        fetch: suspend () -> PlaybackMarkersResponse,
        maxPolls: Int = MAX_POLLS,
        intervalMs: Long = INTERVAL_MS,
        wait: suspend (Long) -> Unit = { delay(it) },
        onResult: (PlaybackMarkersResponse) -> Unit
    ) {
        var polls = 0
        while (true) {
            foreground.first { it }
            if (!isCurrent()) return
            val response = fetch()
            currentCoroutineContext().ensureActive()
            if (!isCurrent()) return
            onResult(response)
            if (!response.isAnalysisPending || polls >= maxPolls || intervalMs <= 0L) return
            polls++
            wait(intervalMs)
        }
    }
}

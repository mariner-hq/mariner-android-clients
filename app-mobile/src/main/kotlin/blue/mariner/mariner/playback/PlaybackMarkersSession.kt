package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MarkersSnapshot(
    val chapters: PlaybackChaptersUi = PlaybackChaptersUi.Unavailable,
    val currentChapterIndex: Int = -1,
    val activeSkipMarker: PlaybackSkipUi? = null
)

/**
 * Loads markers once per online item, polling bounded while analysis is
 * pending and pausing the poll window while the app is backgrounded.
 */
internal class PlaybackMarkersSession(
    private val gateway: PlaybackGateway,
    private val errorMessages: MarinerErrorMessages,
    private val scope: CoroutineScope,
    private val timing: PlaybackTiming,
    private val onChanged: () -> Unit,
    private val onUnauthorized: () -> Unit
) {
    private sealed interface State {
        data object Unavailable : State

        data object Loading : State

        data object Loaded : State

        data class Failed(val message: String) : State
    }

    private var itemId: String = ""
    private var state: State = State.Unavailable
    private var response: PlaybackMarkersResponse? = null
    private var job: Job? = null
    private val foreground = MutableStateFlow(true)

    fun reset() {
        job?.cancel()
        job = null
        itemId = ""
        state = State.Unavailable
        response = null
        foreground.value = true
    }

    fun onBackground() {
        foreground.value = false
    }

    fun onForeground() {
        foreground.value = true
    }

    fun start(itemId: String, isCurrent: () -> Boolean) {
        if (this.itemId == itemId && (state is State.Loading || state is State.Loaded)) return
        job?.cancel()
        this.itemId = itemId
        response = null
        state = State.Loading
        job = scope.launch { loadLoop(itemId, isCurrent) }
    }

    private suspend fun loadLoop(itemId: String, isCurrent: () -> Boolean) {
        var polls = 0
        while (true) {
            if (!awaitForeground(isCurrent)) return
            if (!isCurrent()) return
            val mapped = try {
                gateway.markers(itemId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: MarinerError.Unauthorized) {
                if (isCurrent()) onUnauthorized()
                return
            } catch (error: MarinerError) {
                if (!isCurrent()) return
                state = State.Failed(errorMessages.extrasMessage(error))
                response = null
                onChanged()
                return
            }
            if (!isCurrent()) return
            response = mapped
            state = State.Loaded
            onChanged()
            val pending = mapped.isAnalysisPending
            if (!pending || polls >= timing.markersPollMaxAttempts) return
            if (timing.markersPollIntervalMs <= 0L) return
            polls += 1
            withContext(Dispatchers.Default) { delay(timing.markersPollIntervalMs) }
            if (!isCurrent()) return
        }
    }

    private suspend fun awaitForeground(isCurrent: () -> Boolean): Boolean {
        if (!foreground.value) {
            foreground.first { it }
        }
        return isCurrent()
    }

    fun snapshot(itemId: String, positionMs: Long): MarkersSnapshot {
        if (this.itemId != itemId) return MarkersSnapshot()
        return when (val current = state) {
            State.Unavailable -> MarkersSnapshot()
            State.Loading -> MarkersSnapshot(chapters = PlaybackChaptersUi.Loading)
            is State.Failed -> MarkersSnapshot(
                chapters = PlaybackChaptersUi.Failed(current.message)
            )
            State.Loaded -> {
                val markers = response ?: return MarkersSnapshot()
                val chapters = markers.chapters.map { marker ->
                    PlaybackChapterUi(
                        id = marker.id,
                        title = marker.title,
                        startMs = secondsToMs(marker.startSeconds)
                    )
                }
                val positionSeconds = positionMs.coerceAtLeast(0L) / 1000.0
                val activeIndex = markers.activeChapterIndex(positionSeconds)
                val skip = markers.activeSkipMarker(positionSeconds)?.let(::skipUi)
                MarkersSnapshot(
                    chapters = PlaybackChaptersUi.Loaded(
                        chapters = chapters,
                        analysis = markers.analysisStatus,
                        analysisPending = markers.isAnalysisPending
                    ),
                    currentChapterIndex = activeIndex,
                    activeSkipMarker = skip
                )
            }
        }
    }

    fun activeSkipEndMs(itemId: String, positionMs: Long): Long? =
        snapshot(itemId, positionMs).activeSkipMarker?.endMs

    fun previousChapterStartMs(itemId: String, positionMs: Long): Long? {
        val chapters = loadedChapters(itemId) ?: return null
        val index = activeChapterIndex(itemId, positionMs)
        val target = index - 1
        return chapters.getOrNull(target)?.startMs
    }

    fun nextChapterStartMs(itemId: String, positionMs: Long): Long? {
        val chapters = loadedChapters(itemId) ?: return null
        val index = activeChapterIndex(itemId, positionMs)
        val target = if (index < 0) 0 else index + 1
        return chapters.getOrNull(target)?.startMs
    }

    fun chapterStartMs(itemId: String, index: Int): Long? =
        loadedChapters(itemId)?.getOrNull(index)?.startMs

    private fun activeChapterIndex(itemId: String, positionMs: Long): Int {
        val markers = loadedMarkers(itemId) ?: return -1
        return markers.activeChapterIndex(positionMs.coerceAtLeast(0L) / 1000.0)
    }

    private fun loadedChapters(itemId: String): List<PlaybackChapterUi>? {
        val markers = loadedMarkers(itemId) ?: return null
        return markers.chapters.map { marker ->
            PlaybackChapterUi(
                id = marker.id,
                title = marker.title,
                startMs = secondsToMs(marker.startSeconds)
            )
        }
    }

    private fun loadedMarkers(itemId: String): PlaybackMarkersResponse? {
        if (this.itemId != itemId || state !is State.Loaded) return null
        return response
    }

    private fun skipUi(marker: PlaybackMarker): PlaybackSkipUi? {
        val end = marker.endSeconds ?: return null
        if (!end.isFinite() || end <= marker.startSeconds) return null
        return PlaybackSkipUi(
            kind = marker.kind,
            title = marker.title,
            endMs = secondsToMs(end)
        )
    }

    private fun secondsToMs(seconds: Double): Long {
        if (!seconds.isFinite() || seconds <= 0.0) return 0L
        val scaled = seconds * 1000.0
        return if (scaled >= Long.MAX_VALUE.toDouble()) Long.MAX_VALUE else scaled.toLong()
    }
}

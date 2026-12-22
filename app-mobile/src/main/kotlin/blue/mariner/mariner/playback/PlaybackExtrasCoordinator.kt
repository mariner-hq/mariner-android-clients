package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.error.MarinerErrorMessages
import java.util.Locale
import kotlinx.coroutines.CoroutineScope

/** Aggregates subtitle, marker, trickplay and next-up sessions for one player controller. */
internal class PlaybackExtrasCoordinator(
    gateway: PlaybackGateway,
    imageLoader: TrickplayImageLoader,
    errorMessages: MarinerErrorMessages,
    timing: PlaybackTiming,
    scope: CoroutineScope,
    preferences: () -> PlaybackPreferences,
    sleeper: PlaybackCountdownSleeper,
    onChanged: () -> Unit,
    onUnauthorized: () -> Unit,
    onAutoPlayNext: (PlaybackNextUpUi) -> Unit,
    localeProvider: () -> Locale = { Locale.getDefault() },
    audioLanguage: () -> String? = { null }
) {
    private val subtitles = PlaybackSubtitleSession(
        gateway = gateway,
        errorMessages = errorMessages,
        onUnauthorized = onUnauthorized,
        preferences = preferences,
        localeProvider = localeProvider,
        audioLanguage = audioLanguage
    )
    private val markers = PlaybackMarkersSession(
        gateway = gateway,
        errorMessages = errorMessages,
        scope = scope,
        timing = timing,
        onChanged = onChanged,
        onUnauthorized = onUnauthorized
    )
    private val trickplay = PlaybackTrickplaySession(
        gateway = gateway,
        imageLoader = imageLoader,
        scope = scope,
        timing = timing,
        onChanged = onChanged,
        onUnauthorized = onUnauthorized
    )
    private val nextUp = PlaybackNextUpSession(
        gateway = gateway,
        scope = scope,
        timing = timing,
        preferences = preferences,
        sleeper = sleeper,
        onChanged = onChanged,
        onAutoPlay = onAutoPlayNext,
        onUnauthorized = onUnauthorized
    )
    private var itemId: String = ""
    private var local: Boolean = false
    private var nextUpGateItem: String = ""

    fun resetForItem(itemId: String) {
        if (this.itemId != itemId) {
            this.itemId = itemId
            local = false
            subtitles.reset()
            markers.reset()
            trickplay.reset()
            if (nextUpGateItem != itemId) {
                nextUpGateItem = itemId
                nextUp.reset(itemId)
            }
        }
    }

    fun reset() {
        itemId = ""
        local = false
        nextUpGateItem = ""
        subtitles.reset()
        markers.reset()
        trickplay.reset()
        nextUp.reset()
    }

    suspend fun loadSubtitles(itemId: String, isCurrent: () -> Boolean, force: Boolean = false) {
        subtitles.load(itemId, isCurrent, force)
    }

    fun startBackgroundExtras(itemId: String, isCurrent: () -> Boolean) {
        if (this.itemId != itemId) resetForItem(itemId)
        local = false
        nextUp.markOnline()
        markers.start(itemId, isCurrent)
        trickplay.start(itemId, isCurrent)
    }

    fun markLocal(itemId: String) {
        if (this.itemId != itemId) resetForItem(itemId)
        local = true
        markers.reset()
        trickplay.reset()
        nextUp.markLocal()
    }

    fun onBackground() {
        markers.onBackground()
        trickplay.onBackground()
        nextUp.onBackground()
    }

    fun onForeground() {
        markers.onForeground()
        trickplay.onForeground()
        nextUp.onForeground()
    }

    fun onPlaybackEnded() = nextUp.onEndedReached()

    fun updateNextUpPreferences(preferences: PlaybackPreferences) {
        nextUp.updatePreferences(preferences)
    }

    fun isNextUpSettled(): Boolean = local || nextUp.isSettled()

    fun nextUpRemainingSeconds(): Int? = nextUp.remainingSeconds()

    fun isSubtitleAutoChoice(itemId: String): Boolean = subtitles.isAutoChoice(itemId)

    fun selectSubtitle(itemId: String, mode: PlaybackMode?, trackId: String?): Boolean =
        subtitles.select(itemId, mode, trackId)

    fun subtitleRenderPlan(
        itemId: String,
        mode: PlaybackMode?,
        isCurrent: () -> Boolean = { true }
    ): PlaybackSubtitleRenderPlan = subtitles.renderPlan(itemId, mode, isCurrent)

    fun subtitleSnapshot(itemId: String, mode: PlaybackMode?): SubtitleSnapshot =
        subtitles.snapshot(itemId, mode)

    fun subtitleOverlayText(
        itemId: String,
        playerPositionSeconds: Double,
        contentOffsetSeconds: Double
    ): String? = subtitles.overlayText(itemId, playerPositionSeconds, contentOffsetSeconds)

    fun setSubtitleOverlayCues(
        itemId: String,
        trackId: String,
        cues: List<blue.mariner.mariner.core.playback.PlaybackSubtitleCue>
    ) {
        subtitles.setOverlayCues(itemId, trackId, cues)
    }

    fun setSubtitleOverlayError(itemId: String, message: String) {
        subtitles.setOverlayError(itemId, message)
    }

    fun clearSubtitleOverlay(itemId: String? = null) {
        subtitles.clearOverlay(itemId)
    }

    fun hasSubtitleOverlayTrack(itemId: String, trackId: String): Boolean =
        subtitles.hasOverlayTrack(itemId, trackId)

    fun previewAt(itemId: String, positionMs: Long, isCurrent: () -> Boolean) {
        if (local) return
        trickplay.previewAt(itemId, positionMs, isCurrent)
    }

    fun clearPreview() {
        trickplay.clearPreview()
    }

    fun releasePreviewResources() {
        trickplay.releasePreviewResources()
    }

    fun activeSkipEndMs(itemId: String, positionMs: Long): Long? =
        markers.activeSkipEndMs(itemId, positionMs)

    fun previousChapterStartMs(itemId: String, positionMs: Long): Long? =
        markers.previousChapterStartMs(itemId, positionMs)

    fun nextChapterStartMs(itemId: String, positionMs: Long): Long? =
        markers.nextChapterStartMs(itemId, positionMs)

    fun chapterStartMs(itemId: String, index: Int): Long? = markers.chapterStartMs(itemId, index)

    fun evaluateNextUp(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean,
        isCurrent: () -> Boolean
    ) {
        if (local || this.itemId != itemId) return
        nextUp.evaluate(positionMs, durationMs, ended, isCurrent)
    }

    fun clearNextUpOffer() {
        nextUp.clearOffer()
    }

    fun snapshot(
        itemId: String,
        mode: PlaybackMode?,
        positionMs: Long,
        playerPositionSeconds: Double,
        contentOffsetSeconds: Double,
        overlayVisible: Boolean,
        pendingSubtitleSelection: Boolean
    ): PlaybackExtrasUi {
        if (this.itemId != itemId) return PlaybackExtrasUi()
        val available = !local
        if (!available) {
            return PlaybackExtrasUi(available = false)
        }
        val subtitleSnapshot = subtitles.snapshot(itemId, mode)
        val markersSnapshot = markers.snapshot(itemId, positionMs)
        val (trickplayAvailable, preview) = trickplay.snapshot(itemId)
        val overlayText = if (overlayVisible) {
            subtitles.overlayText(itemId, playerPositionSeconds, contentOffsetSeconds)
        } else {
            null
        }
        return PlaybackExtrasUi(
            available = true,
            subtitles = subtitleSnapshot.subtitles,
            selectedSubtitleId = subtitleSnapshot.selectedTrackId,
            effectiveSubtitleId = subtitleSnapshot.effectiveTrackId,
            offSubtitleSelected = subtitleSnapshot.offSelected,
            forcedSubtitleLabel = subtitleSnapshot.forcedSubtitleLabel,
            subtitleOverlayText = overlayText,
            subtitleFileError = subtitleSnapshot.subtitleFileError,
            pendingSubtitleSelection = pendingSubtitleSelection,
            chapters = markersSnapshot.chapters,
            currentChapterIndex = markersSnapshot.currentChapterIndex,
            activeSkipMarker = markersSnapshot.activeSkipMarker,
            trickplayAvailable = trickplayAvailable,
            trickplayPreview = preview,
            nextUp = nextUp.snapshot(),
            nextUpRemainingSeconds = nextUp.remainingSeconds()
        )
    }
}

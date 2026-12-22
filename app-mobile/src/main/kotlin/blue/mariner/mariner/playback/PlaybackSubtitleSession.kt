package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackSubtitleCue
import blue.mariner.mariner.core.playback.PlaybackSubtitleSelection
import blue.mariner.mariner.core.playback.PlaybackSubtitleSelectionPreference
import blue.mariner.mariner.core.playback.PlaybackSubtitleTiming
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.error.MarinerErrorMessages
import java.util.Locale
import kotlinx.coroutines.CancellationException

internal data class SubtitleSnapshot(
    val subtitles: PlaybackSubtitlesUi,
    val selectedTrackId: String?,
    val effectiveTrackId: String?,
    val offSelected: Boolean,
    val forcedSubtitleLabel: String?,
    val subtitleFileError: String?
)

/**
 * Owns subtitle tracks, the user's manual choice, forced rendering fallback
 * and the parsed WebVTT cues for the custom overlay. Media3 side-loading is
 * not used: servable tracks stream through the scoped gateway as bounded VTT.
 */
internal class PlaybackSubtitleSession(
    private val gateway: PlaybackGateway,
    private val errorMessages: MarinerErrorMessages,
    private val onUnauthorized: () -> Unit,
    private val preferences: () -> PlaybackPreferences = { PlaybackPreferences() },
    private val localeProvider: () -> Locale = { Locale.getDefault() },
    private val audioLanguage: () -> String? = { null }
) {
    private sealed interface Choice {
        data object Auto : Choice

        data object Off : Choice

        data class Track(val id: String) : Choice
    }

    private sealed interface LoadState {
        data object Unavailable : LoadState

        data object Loading : LoadState

        data object Loaded : LoadState

        data class Error(val message: String) : LoadState
    }

    private var itemId: String = ""
    private var tracks: List<PlaybackSubtitleTrack> = emptyList()
    private var loadState: LoadState = LoadState.Unavailable
    private var choice: Choice = Choice.Auto
    private var overlayTrackId: String? = null
    private var overlayCues: List<PlaybackSubtitleCue> = emptyList()
    private var overlayError: String? = null

    fun reset() {
        itemId = ""
        tracks = emptyList()
        loadState = LoadState.Unavailable
        choice = Choice.Auto
        clearOverlay()
    }

    fun prepareItem(itemId: String) {
        if (this.itemId == itemId) return
        this.itemId = itemId
        tracks = emptyList()
        loadState = LoadState.Loading
        choice = Choice.Auto
        clearOverlay()
    }

    suspend fun load(itemId: String, isCurrent: () -> Boolean, force: Boolean = false) {
        prepareItem(itemId)
        if (!force && loadState is LoadState.Loaded) return
        if (loadState !is LoadState.Loading) {
            loadState = LoadState.Loading
        }
        if (!isCurrent()) return
        try {
            val fetched = gateway.subtitles(itemId)
            if (!isCurrent()) return
            tracks = fetched
            loadState = LoadState.Loaded
            val selected = choice
            if (selected is Choice.Track && tracks.none { it.id == selected.id }) {
                choice = Choice.Auto
            }
            if (overlayTrackId != null && tracks.none { it.id == overlayTrackId }) {
                clearOverlay()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            if (isCurrent()) onUnauthorized()
        } catch (error: MarinerError) {
            if (!isCurrent()) return
            loadState = LoadState.Error(errorMessages.extrasMessage(error))
        }
    }

    /** True when the choice was accepted; unavailable tracks are rejected. */
    fun select(itemId: String, mode: PlaybackMode?, trackId: String?): Boolean {
        if (this.itemId != itemId) return false
        if (trackId == null) {
            choice = Choice.Off
            return true
        }
        val track = tracks.firstOrNull { it.id == trackId } ?: return false
        if (!isSelectable(track, itemId, mode)) return false
        choice = Choice.Track(trackId)
        return true
    }

    /**
     * Resolves the current rendering plan without throwing from UI callbacks.
     * Unauthorized media resolution routes through the fenced expiry callback
     * and falls back to Off.
     */
    fun renderPlan(
        itemId: String,
        mode: PlaybackMode?,
        isCurrent: () -> Boolean = { true }
    ): PlaybackSubtitleRenderPlan {
        val track = effectiveTrack(itemId, mode) ?: return PlaybackSubtitleRenderPlan.Off
        if (track.servable) {
            val request = try {
                gateway.subtitleMediaRequest(itemId, track.id)
            } catch (_: MarinerError.Unauthorized) {
                if (isCurrent() && this.itemId == itemId) onUnauthorized()
                return PlaybackSubtitleRenderPlan.Off
            } catch (_: MarinerError) {
                return PlaybackSubtitleRenderPlan.Off
            } catch (_: IllegalArgumentException) {
                return PlaybackSubtitleRenderPlan.Off
            }
            return PlaybackSubtitleRenderPlan.Overlay(track.id, request)
        }
        if (mode == PlaybackMode.Hls && track.requiresBurnIn(itemId)) {
            return PlaybackSubtitleRenderPlan.BurnIn(track.id)
        }
        return PlaybackSubtitleRenderPlan.Off
    }

    fun snapshot(itemId: String, mode: PlaybackMode?): SubtitleSnapshot {
        val effective = effectiveTrack(itemId, mode)
        val selectedTrackId = selectedRowTrackId(itemId, mode, effective)
        val offSelected = selectedTrackId == null
        val forcedLabel = if (offSelected && effective?.forced == true) {
            effective.label
        } else {
            null
        }
        val subtitles = when (val state = loadState) {
            LoadState.Unavailable -> PlaybackSubtitlesUi.Unavailable
            LoadState.Loading -> PlaybackSubtitlesUi.Loading
            is LoadState.Error -> PlaybackSubtitlesUi.Error(state.message)
            LoadState.Loaded -> PlaybackSubtitlesUi.Loaded(
                tracks.map { track ->
                    val selectable = isSelectable(track, itemId, mode)
                    val reason = when {
                        selectable -> null
                        !track.servable && track.requiresBurnIn(itemId) ->
                            PlaybackSubtitleUnavailableReason.BurnInRequiresHls
                        else -> PlaybackSubtitleUnavailableReason.Unsupported
                    }
                    PlaybackSubtitleOptionUi(
                        id = track.id,
                        label = track.label,
                        language = track.language,
                        format = track.format,
                        source = track.source,
                        forced = track.forced,
                        hearingImpaired = track.hearingImpaired,
                        isDefault = track.isDefault,
                        servable = track.servable,
                        burnable = track.burnable,
                        downloaded = track.source.equals("downloaded", ignoreCase = true),
                        selectable = selectable,
                        unavailableReason = reason,
                        selected = selectedTrackId == track.id
                    )
                }
            )
        }
        return SubtitleSnapshot(
            subtitles = subtitles,
            selectedTrackId = selectedTrackId,
            effectiveTrackId = effective?.id,
            offSelected = offSelected,
            forcedSubtitleLabel = forcedLabel,
            subtitleFileError = overlayError
        )
    }

    fun effectiveTrackId(itemId: String, mode: PlaybackMode?): String? =
        effectiveTrack(itemId, mode)?.id

    fun overlayText(
        itemId: String,
        playerPositionSeconds: Double,
        contentOffsetSeconds: Double
    ): String? {
        if (this.itemId != itemId || overlayTrackId == null) return null
        return PlaybackSubtitleTiming.activeTextAtContentTime(
            cues = overlayCues,
            playerPositionSeconds = playerPositionSeconds,
            contentOffsetSeconds = contentOffsetSeconds,
            offsetSeconds = 0.0
        )
    }

    fun setOverlayCues(itemId: String, trackId: String, cues: List<PlaybackSubtitleCue>) {
        if (this.itemId != itemId) return
        overlayTrackId = trackId
        overlayCues = cues
        overlayError = null
    }

    fun setOverlayError(itemId: String, message: String) {
        if (this.itemId != itemId) return
        overlayTrackId = null
        overlayCues = emptyList()
        overlayError = message
    }

    fun clearOverlay(itemId: String? = null) {
        if (itemId != null && this.itemId != itemId) return
        overlayTrackId = null
        overlayCues = emptyList()
        overlayError = null
    }

    fun hasOverlayTrack(itemId: String, trackId: String): Boolean =
        this.itemId == itemId && overlayTrackId == trackId

    private fun selectedRowTrackId(
        itemId: String,
        mode: PlaybackMode?,
        effective: PlaybackSubtitleTrack?
    ): String? {
        if (this.itemId != itemId) return null
        val selected = choice
        return when (selected) {
            Choice.Off -> null
            is Choice.Track -> effective?.takeIf { it.id == selected.id }?.id
            Choice.Auto -> autoSelectedTrack()?.id
        }
    }

    private fun autoSelectedTrack(): PlaybackSubtitleTrack? {
        val settings = preferences().normalized()
        return PlaybackSubtitleSelection.selectTrack(
            tracks,
            PlaybackSubtitleSelectionPreference(
                mode = settings.subtitleDefaultMode,
                preferredLanguage = settings.preferredSubtitleLanguage,
                preferForced = settings.preferForced,
                audioLanguage = audioLanguage(),
                deviceLanguages = PlaybackSubtitleSelectionPreference.deviceLanguages(
                    localeProvider()
                )
            )
        )
    }

    fun isAutoChoice(itemId: String): Boolean = this.itemId == itemId && choice is Choice.Auto

    private fun autoTrack(): PlaybackSubtitleTrack? =
        autoSelectedTrack() ?: PlaybackSubtitleSelection.effectiveTrack(null, tracks)

    private fun isSelectable(
        track: PlaybackSubtitleTrack,
        itemId: String,
        mode: PlaybackMode?
    ): Boolean = track.servable ||
        (mode == PlaybackMode.Hls && track.requiresBurnIn(itemId))

    private fun effectiveTrack(itemId: String, mode: PlaybackMode?): PlaybackSubtitleTrack? {
        if (this.itemId != itemId) return null
        val selected = choice
        return when (selected) {
            Choice.Auto -> autoTrack()?.takeIf { isSelectable(it, itemId, mode) }
            Choice.Off -> PlaybackSubtitleSelection.effectiveTrack(null, tracks)
            is Choice.Track -> {
                val track = tracks.firstOrNull { it.id == selected.id }
                when {
                    track == null -> null
                    track.servable -> track
                    mode == PlaybackMode.Hls && track.requiresBurnIn(itemId) -> track
                    else -> null
                }
            }
        }
    }
}

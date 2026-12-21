package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSubtitlePlan
import blue.mariner.mariner.core.playback.PlaybackSubtitlePreferenceMode
import blue.mariner.mariner.core.playback.PlaybackSubtitleSelection
import blue.mariner.mariner.core.playback.PlaybackSubtitleSelectionPreference
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.error.MarinerErrorMessages
import java.net.SocketTimeoutException
import java.util.Locale
import kotlinx.coroutines.CancellationException

internal data class SubtitleSnapshot(
    val subtitles: PlaybackSubtitlesUi,
    val selectedTrackId: String?,
    val offSelected: Boolean
)

/** Owns subtitle tracks, selection and rendering plans for online playback. */
internal class PlaybackSubtitleSession(
    private val gateway: PlaybackGateway,
    private val errorMessages: MarinerErrorMessages,
    private val onUnauthorized: () -> Unit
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

    fun reset() {
        itemId = ""
        tracks = emptyList()
        loadState = LoadState.Unavailable
        choice = Choice.Auto
    }

    fun prepareItem(itemId: String) {
        if (this.itemId == itemId) return
        this.itemId = itemId
        tracks = emptyList()
        loadState = LoadState.Loading
        choice = Choice.Auto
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
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            if (isCurrent()) onUnauthorized()
        } catch (error: MarinerError) {
            if (!isCurrent()) return
            loadState = LoadState.Error(errorMessages.extrasMessage(error))
        }
    }

    fun failIfLoading(itemId: String) {
        if (this.itemId != itemId) return
        if (loadState !is LoadState.Loading) return
        loadState = LoadState.Error(
            errorMessages.extrasMessage(MarinerError.Network(SocketTimeoutException()))
        )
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

    fun renderPlan(itemId: String, mode: PlaybackMode?): PlaybackSubtitleRenderPlan {
        val track = effectiveTrack(itemId, mode) ?: return PlaybackSubtitleRenderPlan.Off
        if (track.servable) {
            val url = try {
                gateway.subtitleMediaRequest(itemId, track.id).urlString
            } catch (_: IllegalArgumentException) {
                return PlaybackSubtitleRenderPlan.Off
            }
            return when (
                val plan = PlaybackSubtitleSelection.planSideLoad(track, itemId, url)
            ) {
                is PlaybackSubtitlePlan.SideLoad ->
                    PlaybackSubtitleRenderPlan.SideLoad(plan.configuration)
                else -> PlaybackSubtitleRenderPlan.Off
            }
        }
        if (mode == PlaybackMode.Hls && track.requiresBurnIn(itemId)) {
            return PlaybackSubtitleRenderPlan.BurnIn(track.id)
        }
        return PlaybackSubtitleRenderPlan.Off
    }

    fun snapshot(itemId: String, mode: PlaybackMode?): SubtitleSnapshot {
        val effective = effectiveTrack(itemId, mode)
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
                        selected = effective?.id == track.id
                    )
                }
            )
        }
        val selectedId = effective?.id
        return SubtitleSnapshot(
            subtitles = subtitles,
            selectedTrackId = selectedId,
            offSelected = selectedId == null
        )
    }

    private fun isSelectable(
        track: PlaybackSubtitleTrack,
        itemId: String,
        mode: PlaybackMode?
    ): Boolean = track.servable ||
        (mode == PlaybackMode.Hls && track.requiresBurnIn(itemId))

    private fun effectiveTrack(itemId: String, mode: PlaybackMode?): PlaybackSubtitleTrack? {
        if (this.itemId != itemId) return null
        return when (val current = choice) {
            Choice.Auto -> PlaybackSubtitleSelection.selectTrack(
                tracks,
                PlaybackSubtitleSelectionPreference(
                    mode = PlaybackSubtitlePreferenceMode.Always,
                    preferredLanguage = "",
                    deviceLanguages = PlaybackSubtitleSelectionPreference.deviceLanguages(
                        Locale.getDefault()
                    )
                )
            )
            Choice.Off -> PlaybackSubtitleSelection.effectiveTrack(null, tracks)
            is Choice.Track -> {
                val track = tracks.firstOrNull { it.id == current.id }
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

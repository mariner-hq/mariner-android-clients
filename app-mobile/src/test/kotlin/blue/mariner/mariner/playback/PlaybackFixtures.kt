package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason

internal val playingVideo = PlaybackUiState(
    itemId = "item-1",
    title = "Arrival",
    phase = PlaybackUiPhase.Ready,
    positionMs = 30_000L,
    durationMs = 120_000L,
    isPlaying = true,
    mode = PlaybackMode.Direct,
    reason = PlaybackReason.DirectSupported
)
internal val pausedVideo = playingVideo.copy(isPlaying = false)

internal fun chapters(count: Int = 2) = PlaybackChaptersUi.Loaded(
    chapters = (0 until count).map { index ->
        PlaybackChapterUi("c$index", "Chapter ${index + 1}", index * 10_000L)
    },
    analysis = PlaybackMarkerAnalysisState.Completed,
    analysisPending = false
)

internal val playbackCallbacks = PlaybackScreenCallbacks(
    onClose = {},
    onRetry = {},
    onTogglePlayPause = {},
    onSeek = {},
    onReplay = {},
    onResumeFromPrompt = {},
    onRestartFromPrompt = {},
    onDismissNextUp = {},
    onSelectSubtitle = {},
    onReloadSubtitles = {},
    onSkipMarker = {},
    onPreviousChapter = {},
    onNextChapter = {},
    onSeekChapter = {},
    onPreviewTrickplay = {},
    onClearTrickplayPreview = {},
    onManageSubtitles = {},
    onPlayNext = { _, _ -> }
)

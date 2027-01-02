package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.NativeOption

internal data class PlaybackScreenCallbacks(
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onReplay: () -> Unit,
    val onResumeFromPrompt: () -> Unit,
    val onRestartFromPrompt: () -> Unit,
    val onDismissNextUp: () -> Unit,
    val onSelectSubtitle: (String?) -> Unit,
    val onReloadSubtitles: () -> Unit,
    val onSkipMarker: () -> Unit,
    val onPreviousChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onSeekChapter: (Int) -> Unit,
    val onPreviewTrickplay: (Long) -> Unit,
    val onClearTrickplayPreview: () -> Unit,
    val onManageSubtitles: () -> Unit,
    val onPlayNext: (String, String) -> Unit,
    val onNativeOption: (NativeOption) -> Unit = {},
    val onEpisode: (EpisodeIntent) -> Unit = {},
    val onMinimize: (() -> Unit)? = null,
    val onPictureInPicture: (() -> Unit)? = null
)

/** Transport commands restart the idle deadline. Scrub and panel lifetimes own their own holds. */
internal fun PlaybackScreenCallbacks.withTransportActivity(
    controls: PlaybackControlsVisibility
): PlaybackScreenCallbacks {
    fun transport(action: () -> Unit): () -> Unit = {
        controls.onInteraction()
        action()
    }
    return copy(
        onRetry = transport(onRetry),
        onEpisode = {
            controls.onInteraction()
            onEpisode(it)
        },
        onTogglePlayPause = transport(onTogglePlayPause),
        onSeek = { position ->
            controls.onInteraction()
            onSeek(position)
        },
        onReplay = transport(onReplay),
        onResumeFromPrompt = transport(onResumeFromPrompt),
        onRestartFromPrompt = transport(onRestartFromPrompt),
        onSkipMarker = transport(onSkipMarker),
        onPreviousChapter = transport(onPreviousChapter),
        onNextChapter = transport(onNextChapter)
    )
}

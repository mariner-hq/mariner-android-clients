package blue.mariner.mariner.playback

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Owns the playback session controller and its ViewModel-scoped coroutines. */
@HiltViewModel
class PlaybackViewModel @Inject constructor(
    playbackGateway: PlaybackGateway,
    sessionGateway: SessionGateway,
    engine: PlaybackEngine,
    capabilities: PlaybackCapabilities,
    errorMessages: MarinerErrorMessages,
    ticker: PlaybackTicker,
    clientSessionIdProvider: PlaybackClientSessionIdProvider,
    timing: PlaybackTiming,
    localPlaybackAccess: LocalPlaybackAccess,
    trickplayImageLoader: TrickplayImageLoader,
    @ApplicationContext context: Context
) : ViewModel() {
    private val controller = PlaybackSessionController(
        playbackGateway = playbackGateway,
        sessionGateway = sessionGateway,
        engine = engine,
        capabilities = capabilities,
        errorMessages = errorMessages,
        ticker = ticker,
        clientSessionIdProvider = clientSessionIdProvider,
        timing = timing,
        localPlaybackAccess = localPlaybackAccess,
        context = context,
        scope = viewModelScope,
        trickplayImageLoader = trickplayImageLoader
    )

    val uiState: StateFlow<PlaybackUiState> = controller.uiState

    internal val playbackEngine: PlaybackEngine
        get() = controller.playbackEngine

    fun load(itemId: String, title: String) = controller.load(itemId, title)

    fun retry() = controller.retry()

    fun replay() = controller.replay()

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun selectSubtitle(trackId: String?) = controller.selectSubtitle(trackId)

    fun reloadSubtitles() = controller.reloadSubtitles()

    fun skipActiveMarker() = controller.skipActiveMarker()

    fun previousChapter() = controller.previousChapter()

    fun nextChapter() = controller.nextChapter()

    fun seekToChapter(index: Int) = controller.seekToChapter(index)

    fun previewTrickplay(positionMs: Long) = controller.previewTrickplay(positionMs)

    fun clearTrickplayPreview() = controller.clearTrickplayPreview()

    fun onBackground() = controller.onBackground()

    fun onForeground() = controller.onForeground()

    fun close() = controller.close()

    override fun onCleared() {
        controller.dispose()
    }
}

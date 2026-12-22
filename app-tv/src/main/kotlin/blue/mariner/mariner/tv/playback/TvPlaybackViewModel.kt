package blue.mariner.mariner.tv.playback

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Owns the TV playback session controller and its ViewModel-scoped coroutines. */
@HiltViewModel
class TvPlaybackViewModel @Inject constructor(
    gateway: TvGateway,
    sessionGateway: SessionGateway,
    engine: TvPlaybackEngine,
    capabilities: PlaybackCapabilities,
    errorMessages: TvErrorMessages,
    ticker: TvPlaybackTicker,
    clientSessionIdProvider: TvPlaybackClientSessionIdProvider,
    timing: TvPlaybackTiming,
    @ApplicationContext context: Context
) : ViewModel() {
    private val controller = TvPlaybackSessionController(
        gateway = gateway,
        sessionGateway = sessionGateway,
        engine = engine,
        capabilities = capabilities,
        errorMessages = errorMessages,
        ticker = ticker,
        clientSessionIdProvider = clientSessionIdProvider,
        timing = timing,
        context = context,
        scope = viewModelScope
    )

    val uiState: StateFlow<TvPlaybackUiState> = controller.uiState

    internal val playbackEngine: TvPlaybackEngine
        get() = controller.playbackEngine

    fun load(itemId: String, title: String) = controller.load(itemId, title)

    fun retry() = controller.retry()

    fun replay() = controller.replay()

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun onBackground() = controller.onBackground()

    fun onForeground() = controller.onForeground()

    fun close() = controller.close()

    override fun onCleared() {
        controller.dispose()
    }
}

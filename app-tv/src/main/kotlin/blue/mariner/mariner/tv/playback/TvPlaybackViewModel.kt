package blue.mariner.mariner.tv.playback

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.playback.PlaybackMarker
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
    @ApplicationContext context: Context,
    changes: TvPlaybackChanges = TvPlaybackChanges()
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
        scope = viewModelScope,
        changes = changes
    )
    private val application = context.applicationContext as? Application
    private val lifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            controller.onForeground()
        }

        override fun onActivityStopped(activity: Activity) {
            if (!activity.isChangingConfigurations) {
                controller.onBackground()
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
    private var lifecycleRegistered = false

    init {
        application?.registerActivityLifecycleCallbacks(lifecycleCallbacks)
        lifecycleRegistered = application != null
    }

    val uiState: StateFlow<TvPlaybackUiState> = controller.uiState
    internal val episodeNavigation = controller.episodeNavigation

    internal val playbackEngine: TvPlaybackEngine
        get() = controller.playbackEngine

    fun load(itemId: String, title: String) = controller.load(itemId, title)

    fun retry() = controller.retry()

    fun switchAudio(option: NativeOption) = controller.switchAudio(option)

    fun replay() = controller.replay()

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun selectMarker(marker: PlaybackMarker) = controller.selectMarker(marker)

    fun onBackground() = controller.onBackground()

    fun onForeground() = controller.onForeground()

    fun close() {
        unregisterLifecycle()
        controller.close()
    }

    private fun unregisterLifecycle() {
        if (!lifecycleRegistered) return
        lifecycleRegistered = false
        application?.unregisterActivityLifecycleCallbacks(lifecycleCallbacks)
    }

    override fun onCleared() {
        unregisterLifecycle()
        controller.dispose()
    }
}

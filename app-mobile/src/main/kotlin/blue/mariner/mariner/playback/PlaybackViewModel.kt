package blue.mariner.mariner.playback

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharedFlow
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
    preferencesSource: PlaybackPreferencesSource,
    countdownSleeper: PlaybackCountdownSleeper,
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
        trickplayImageLoader = trickplayImageLoader,
        preferencesSource = preferencesSource,
        countdownSleeper = countdownSleeper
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

    val uiState: StateFlow<PlaybackUiState> = controller.uiState

    val events: SharedFlow<PlaybackEvent> = controller.events

    internal val playbackEngine: PlaybackEngine
        get() = controller.playbackEngine

    fun load(itemId: String, title: String) = controller.load(itemId, title)

    internal fun loadMusic(itemId: String, title: String, play: Boolean) =
        controller.load(itemId, title, musicStart = play)

    internal val minimized: Boolean get() = controller.minimized

    internal fun minimize() = controller.minimize()

    internal fun showFullscreen(itemId: String, title: String) =
        controller.showFullscreen(itemId, title)

    fun retry() = controller.retry()

    fun switchAudio(option: NativeOption) = controller.switchAudio(option)

    fun replay() = controller.replay()

    fun resumeFromPrompt() = controller.resumeFromPrompt()

    fun restartFromPrompt() = controller.restartFromPrompt()

    fun cancelResumePrompt() = controller.cancelResumePrompt()

    fun dismissNextUp() = controller.dismissNextUp()

    internal fun episode(itemId: String, intent: EpisodeIntent) =
        controller.episodes.handle(itemId, intent)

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

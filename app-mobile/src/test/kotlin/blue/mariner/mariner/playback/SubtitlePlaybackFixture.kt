package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.FakeSessionGateway
import org.junit.Rule

internal fun vtt(start: String, end: String, text: String): String =
    "WEBVTT\n\n$start --> $end\n$text\n"

/** One player per test, with discovery and media responses configured before load. */
internal abstract class SubtitlePlaybackFixture {
    @get:Rule
    val playbackRule = PlaybackTestRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val gateway = FakePlaybackGateway()
    protected val engine = FakePlaybackEngine()
    protected val ticker = FakePlaybackTicker()
    protected val session = FakeSessionGateway()
    protected val viewModel by lazy {
        playbackRule.createPlaybackViewModel(context, gateway, session, engine, ticker)
    }

    protected suspend fun prepare(title: String = "Arrival") {
        viewModel.load("item-1", title)
        awaitCondition { engine.prepares.size == 1 }
    }

    protected suspend fun start(title: String = "Arrival") {
        prepare(title)
        engine.emit(PlaybackEngineEvent.Ready)
    }

    protected fun useTrackCues() {
        gateway.subtitleVttFetchHandler = { call ->
            SubtitleVttFetchResult.Success(
                vtt("00:00:00.000", "00:01:00.000", "Cue ${call.trackId}")
            )
        }
    }
}

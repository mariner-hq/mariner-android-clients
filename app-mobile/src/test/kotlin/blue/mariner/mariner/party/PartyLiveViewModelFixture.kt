package blue.mariner.mariner.party

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.FakePlaybackEngine
import blue.mariner.mariner.playback.FakePlaybackPreferencesSource
import blue.mariner.mariner.playback.FakePlaybackTicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Rule

/** Every live scenario owns a real store and a leave scope that outlives that store. */
internal abstract class PartyLiveViewModelFixture : ViewModelStoreOwner {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    override val viewModelStore = ViewModelStore()
    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val session = PartySessionFixture()
    protected val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 16)
    protected val gateway = FakePartyGateway().apply { partyEventsHandler = { stream } }
    protected val engine = FakePlaybackEngine()
    protected val ticker = FakePlaybackTicker()
    protected val clock = FakePartyClock()
    protected var sleeper: PartySleeper = FakePartySleeper()
    protected var timing = PartyTiming()
    protected var preferences = FakePlaybackPreferencesSource()
    private val leaveJob = SupervisorJob()

    protected val viewModel by lazy {
        val leaveScope = CoroutineScope(leaveJob + Dispatchers.Main.immediate)
        val factory = viewModelFactory {
            initializer {
                PartyLiveViewModel(
                    sessionGateway = session,
                    partyGateway = gateway,
                    engine = engine,
                    ticker = ticker,
                    errorMessages = MarinerErrorMessages(context),
                    sleeper = sleeper,
                    timing = timing,
                    clock = clock,
                    leaveDispatcher = PartyLeaveDispatcher(gateway, session, leaveScope),
                    preferencesSource = preferences,
                    context = context
                )
            }
        }
        ViewModelProvider(this, factory)[PartyLiveViewModel::class.java]
    }

    @After
    fun clearPlayer() {
        viewModelStore.clear()
        leaveJob.cancel()
    }

    protected suspend fun loadPrepared() {
        viewModel.load("party-1")
        viewModel.uiState.awaitState { engine.prepares.size == 1 }
    }

    protected suspend fun loadReady() {
        loadPrepared()
        emitReadyAndAwaitPlayback()
    }

    protected suspend fun emitReadyAndAwaitPlayback(): PartyLiveUiState {
        engine.emit(PlaybackEngineEvent.Ready)
        return viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
    }

    protected fun liveRoomWithoutViewer() = samplePartyDetail(
        state = PartyState.Live,
        seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
    )

    protected suspend fun emitStreamFailure(): PartyLiveUiState {
        check(
            stream.tryEmit(
                roomFrame("party.ended", """{"event":"party.ended","reason":"stream_failed"}""")
            )
        )
        return viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
    }

    protected fun emitReplacementTransport() {
        emitTransport(
            sessionId = "party-session-2",
            startSeconds = 20.0,
            position = 35.0,
            playing = true
        )
    }

    protected fun emitTransport(
        position: Double,
        playing: Boolean,
        pausedBy: PartyMember? = null,
        sessionId: String = "party-session-1",
        startSeconds: Double = 10.0,
        subtitleTrackId: String? = null
    ) {
        val frame = transportFrame(
            sessionId = sessionId,
            startSeconds = startSeconds,
            position = position,
            playing = playing,
            pausedBy = pausedBy,
            subtitleTrackId = subtitleTrackId
        )
        check(stream.tryEmit(frame))
    }
}

internal fun transportFrame(
    sessionId: String,
    startSeconds: Double,
    position: Double,
    playing: Boolean,
    pausedBy: PartyMember?,
    subtitleTrackId: String?
): SseStreamEvent {
    val paused = pausedBy?.let {
        """{"user_id":"${it.userId}","display_name":"${it.displayName}","avatar_key":null}"""
    } ?: "null"
    val subtitle = subtitleTrackId?.let { "\"$it\"" } ?: "null"
    return roomFrame(
        "party.transport",
        """{"event":"party.transport","transport":{"playing":$playing,
            "position_seconds":$position,"paused_by":$paused,
            "session":{"session_id":"$sessionId","session_start_seconds":$startSeconds,
            "tier_names":["720p"],"subtitle_track_id":$subtitle}}}"""
    )
}

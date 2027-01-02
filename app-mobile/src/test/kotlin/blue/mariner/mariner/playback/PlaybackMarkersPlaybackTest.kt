package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackMarkersPlaybackTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `disabled markers are unavailable while an unmarked movie loads empty`() = runTest {
        val gateway = FakePlaybackGateway()
        val session = PlaybackMarkersSession(
            gateway,
            MarinerErrorMessages(context),
            this,
            testPlaybackTiming,
            onChanged = {},
            onUnauthorized = { error("Unexpected session expiry") }
        )
        suspend fun load(id: String): PlaybackChaptersUi {
            session.start(id) { true }
            testScheduler.runCurrent()
            return session.snapshot(id, 0).chapters
        }

        gateway.markersHandler = { sampleMarkersResponse() }
        val empty = load("movie") as PlaybackChaptersUi.Loaded
        assertTrue(empty.chapters.isEmpty())
        assertEquals(PlaybackMarkerAnalysisState.Completed, empty.analysis)

        for (failure in listOf(
            MarinerError.Server(404),
            MarinerError.Server(500),
            MarinerError.Server(503),
            MarinerError.Server(503, code = "service_unavailable", retryAfterSeconds = 5),
            MarinerError.Decoding(IllegalArgumentException())
        )) {
            gateway.markersHandler = { throw failure }
            assertTrue(load("failed") is PlaybackChaptersUi.Failed)
        }
        gateway.markersHandler = {
            throw MarinerError.Server(503, "internal server error", "service_unavailable")
        }
        assertEquals(PlaybackChaptersUi.Unavailable, load("disabled"))
    }

    @Test
    fun `markers map chapters and intro skip windows and hide after window ends`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = {
            sampleMarkersResponse(
                markers = listOf(
                    sampleMarker(id = "ch-1", startSeconds = 10.0, title = "One"),
                    sampleMarker(id = "ch-2", startSeconds = 60.0, title = "Two"),
                    sampleMarker(
                        id = "intro",
                        kind = PlaybackMarkerKind.Intro,
                        startSeconds = 30.0,
                        endSeconds = 45.0,
                        title = "Opening"
                    ),
                    sampleMarker(
                        id = "credits",
                        kind = PlaybackMarkerKind.Credits,
                        startSeconds = 80.0,
                        endSeconds = 95.0,
                        title = "Credits"
                    )
                )
            )
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        val loaded = viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready &&
                it.extras.chapters is PlaybackChaptersUi.Loaded
        }
        assertEquals(listOf("item-1"), gateway.markersRequests)
        val chapters = loaded.extras.chapters as PlaybackChaptersUi.Loaded
        assertEquals(listOf("ch-1", "ch-2"), chapters.chapters.map { it.id })
        assertEquals(-1, loaded.extras.currentChapterIndex)
        assertNull(loaded.extras.activeSkipMarker)

        engine.positionMs = 35_000L
        ticker.tick()
        val inIntro = viewModel.uiState.awaitState {
            it.extras.activeSkipMarker != null && it.extras.currentChapterIndex == 0
        }
        val skip = requireNotNull(inIntro.extras.activeSkipMarker)
        assertEquals(PlaybackMarkerKind.Intro, skip.kind)
        assertEquals(45_000L, skip.endMs)
        assertEquals("Opening", skip.title)

        viewModel.skipActiveMarker()
        awaitCondition { engine.seekCalls.isNotEmpty() }
        assertEquals(45_000L, engine.seekCalls.last())
        val skipped = viewModel.uiState.awaitState { it.extras.activeSkipMarker == null }
        assertNull(skipped.extras.activeSkipMarker)

        engine.positionMs = 82_000L
        ticker.tick()
        val credits = viewModel.uiState.awaitState { it.extras.activeSkipMarker != null }
        assertEquals(PlaybackMarkerKind.Credits, credits.extras.activeSkipMarker?.kind)
        assertEquals(95_000L, credits.extras.activeSkipMarker?.endMs)

        engine.positionMs = 99_000L
        ticker.tick()
        val endedWindow = viewModel.uiState.awaitState { it.extras.activeSkipMarker == null }
        assertNull(endedWindow.extras.activeSkipMarker)
        assertEquals(1, endedWindow.extras.currentChapterIndex)
        viewModel.close()
    }

    @Test
    fun `previous next and chapter list seek to chapter starts`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = {
            sampleMarkersResponse(
                listOf(
                    sampleMarker(id = "ch-1", startSeconds = 10.0, title = "One"),
                    sampleMarker(id = "ch-2", startSeconds = 60.0, title = "Two")
                )
            )
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.chapters is PlaybackChaptersUi.Loaded
        }

        engine.positionMs = 5_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.extras.currentChapterIndex == -1 }
        viewModel.nextChapter()
        awaitCondition { engine.seekCalls.size == 1 }
        assertEquals(10_000L, engine.seekCalls.last())

        engine.positionMs = 70_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.extras.currentChapterIndex == 1 }
        viewModel.previousChapter()
        awaitCondition { engine.seekCalls.size == 2 }
        assertEquals(10_000L, engine.seekCalls.last())

        viewModel.seekToChapter(1)
        awaitCondition { engine.seekCalls.size == 3 }
        assertEquals(60_000L, engine.seekCalls.last())

        engine.positionMs = 95_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.extras.currentChapterIndex == 1 }
        val callsBefore = engine.seekCalls.size
        viewModel.nextChapter()
        withContext(Dispatchers.Default) { delay(20L) }
        assertEquals(callsBefore, engine.seekCalls.size)
        viewModel.close()
    }

    @Test
    fun `pending analysis polls while pending and stops when completed`() = runTest {
        val gateway = FakePlaybackGateway()
        var calls = 0
        gateway.markersHandler = {
            calls += 1
            if (calls < 2) {
                sampleMarkersResponse(
                    emptyList(),
                    PlaybackMarkerAnalysisState.Pending
                )
            } else {
                sampleMarkersResponse(
                    listOf(sampleMarker(id = "ch-1", startSeconds = 20.0)),
                    PlaybackMarkerAnalysisState.Completed
                )
            }
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)

        val loaded = viewModel.uiState.awaitState {
            val chapters = it.extras.chapters
            chapters is PlaybackChaptersUi.Loaded &&
                chapters.analysis == PlaybackMarkerAnalysisState.Completed &&
                chapters.chapters.size == 1
        }
        assertEquals(2, calls)
        val chapters = loaded.extras.chapters as PlaybackChaptersUi.Loaded
        assertEquals("ch-1", chapters.chapters.single().id)
        withContext(Dispatchers.Default) { delay(40L) }
        assertEquals(2, calls)
        viewModel.close()
    }

    @Test
    fun `pending polling is bounded and failed or malformed markers stay hidden honestly`() =
        runTest {
            val pendingGateway = FakePlaybackGateway()
            pendingGateway.markersHandler = {
                sampleMarkersResponse(emptyList(), PlaybackMarkerAnalysisState.Pending)
            }
            val pendingEngine = FakePlaybackEngine()
            val pendingViewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = pendingGateway,
                engine = pendingEngine
            )
            pendingViewModel.load("item-1", "Pending")
            awaitCondition { pendingEngine.prepares.size == 1 }
            pendingEngine.emit(PlaybackEngineEvent.Ready)
            val pendingState = pendingViewModel.uiState.awaitState {
                it.extras.chapters is PlaybackChaptersUi.Loaded
            }
            val loaded = pendingState.extras.chapters as PlaybackChaptersUi.Loaded
            assertTrue(loaded.analysisPending)
            assertTrue(loaded.chapters.isEmpty())
            awaitCondition {
                pendingGateway.markersRequests.size ==
                    1 + testPlaybackTiming.markersPollMaxAttempts
            }
            withContext(Dispatchers.Default) { delay(30L) }
            assertEquals(
                1 + testPlaybackTiming.markersPollMaxAttempts,
                pendingGateway.markersRequests.size
            )
            pendingViewModel.close()

            val failedGateway = FakePlaybackGateway()
            failedGateway.markersHandler = {
                sampleMarkersResponse(
                    listOf(
                        sampleMarker(id = "bad", startSeconds = Double.NaN),
                        sampleMarker(
                            id = "bad-end",
                            kind = PlaybackMarkerKind.Intro,
                            startSeconds = 10.0,
                            endSeconds = 5.0
                        )
                    ),
                    PlaybackMarkerAnalysisState.Failed
                )
            }
            val failedViewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = failedGateway,
                engine = FakePlaybackEngine()
            )
            failedViewModel.load("item-1", "Failed")
            val failed = failedViewModel.uiState.awaitState {
                it.extras.chapters is PlaybackChaptersUi.Loaded
            }
            val failedChapters = failed.extras.chapters as PlaybackChaptersUi.Loaded
            assertEquals(PlaybackMarkerAnalysisState.Failed, failedChapters.analysis)
            assertTrue(failedChapters.chapters.isEmpty())
            assertNull(failed.extras.activeSkipMarker)
            failedViewModel.close()
        }

    @Test
    fun `marker load failure does not block playback and shows localized message`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = { throw MarinerError.Network(IOException("offline")) }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        val state = viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.chapters is PlaybackChaptersUi.Failed
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            (state.extras.chapters as PlaybackChaptersUi.Failed).message
        )
        assertEquals(PlaybackUiPhase.Ready, state.phase)
        viewModel.close()
    }

    @Test
    fun `marker unauthorized routes session expiry and releases playback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        awaitCondition { session.unauthorizedCalls == 1 && engine.releaseCount == 1 }
        assertNull(session.session.value)
        viewModel.close()
    }

    @Test
    fun `chapter seeks are ignored while ended or failed`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = {
            sampleMarkersResponse(
                listOf(
                    sampleMarker(id = "ch-1", startSeconds = 10.0, title = "One"),
                    sampleMarker(id = "ch-2", startSeconds = 60.0, title = "Two")
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.chapters is PlaybackChaptersUi.Loaded
        }
        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
        viewModel.seekToChapter(1)
        viewModel.nextChapter()
        viewModel.previousChapter()
        withContext(Dispatchers.Default) { delay(30L) }
        assertTrue(engine.seekCalls.isEmpty())
        viewModel.close()

        val failedGateway = FakePlaybackGateway()
        failedGateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        failedGateway.markersHandler = {
            sampleMarkersResponse(listOf(sampleMarker(id = "ch-1", startSeconds = 10.0)))
        }
        val failedEngine = FakePlaybackEngine()
        failedEngine.prepareFailure = null
        val failedViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = failedGateway,
            engine = failedEngine
        )
        failedViewModel.load("item-1", "Arrival")
        awaitCondition { failedEngine.prepares.size == 1 }
        failedEngine.emit(PlaybackEngineEvent.Ready)
        failedViewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.chapters is PlaybackChaptersUi.Loaded
        }
        failedEngine.emit(PlaybackEngineEvent.Failed())
        failedViewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        failedViewModel.seekToChapter(0)
        failedViewModel.nextChapter()
        withContext(Dispatchers.Default) { delay(30L) }
        assertTrue(failedEngine.seekCalls.isEmpty())
        failedViewModel.close()
    }

    @Test
    fun `pending marker polling pauses in background and resumes in foreground`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.markersHandler = {
            sampleMarkersResponse(emptyList(), PlaybackMarkerAnalysisState.Pending)
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(
            markersPollIntervalMs = 20L,
            markersPollMaxAttempts = 6
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { gateway.markersRequests.size == 1 }
        viewModel.onBackground()
        withContext(Dispatchers.Default) { delay(80L) }
        assertEquals(1, gateway.markersRequests.size)
        viewModel.onForeground()
        awaitCondition { gateway.markersRequests.size >= 2 }
        viewModel.close()
        withContext(Dispatchers.Default) { delay(40L) }
    }

    @Test
    fun `default marker poll budget matches sixty second apple window`() {
        val timing = PlaybackTiming()
        assertEquals(5_000L, timing.markersPollIntervalMs)
        assertEquals(12, timing.markersPollMaxAttempts)
        assertEquals(5_000L, timing.trickplayManifestPollIntervalMs)
        assertEquals(12, timing.trickplayManifestPollMaxAttempts)
    }
}

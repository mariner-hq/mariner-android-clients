package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMarkerPolling
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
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
class TvPlaybackMarkersTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val engine = FakeTvPlaybackEngine()
    private val session = FakeTvSessionGateway()
    private val ticker = FakeTvPlaybackTicker()
    private val intro = PlaybackMarker("intro", PlaybackMarkerKind.Intro, 5.0, 15.125)
    private val credits = PlaybackMarker("credits", PlaybackMarkerKind.Credits, 90.0, 95.0)
    private val chapter = PlaybackMarker("chapter", PlaybackMarkerKind.Chapter, 10.25)
    private val response = PlaybackMarkersResponse(listOf(intro, chapter, credits))
    private val gateway = FakeTvGateway().apply { markersHandler = { response } }
    private val player by lazy {
        createTvPlaybackViewModel(context, gateway, session, engine, ticker)
    }

    @Test
    fun `skip verifies live position and saves the exact seek without replacing direct play`() =
        runTest {
            player.loadAndAwaitPrepare(engine, "Movie")
            player.emitReadyAndAwaitState(engine)
            val initial = player.uiState.value.markers
            assertEquals(intro, initial.skip)
            assertEquals(-1, initial.currentChapter)
            engine.positionMs = 16_000
            player.selectMarker(intro)
            assertTrue(engine.seekCalls.isEmpty())
            engine.positionMs = 7_000
            player.selectMarker(intro)
            assertNull(player.uiState.value.markers.skip)
            assertEquals(0, player.uiState.value.markers.currentChapter)
            awaitTvCondition { gateway.updateRequests.isNotEmpty() }
            assertEquals(15.125, gateway.updateRequests.last().second.positionSeconds, 0.001)
            engine.positionMs = 60_000
            ticker.tick()
            assertEquals(credits, player.uiState.value.markers.skip)
            player.selectMarker(credits)
            assertEquals(listOf(15_125L, 95_000L), engine.seekCalls)
            assertEquals(1, engine.prepares.size)
            player.close()
        }

    @Test
    fun `HLS absolute chapters reanchor before reader start and credits stay just inside EOF`() =
        runTest {
            val hls = pendingHlsGateway()
            hls.technicalInfoHandler = {
                sampleTvTechnicalInfo(container = "unsupported").copy(
                    audioTracks = listOf(AudioTrackResponse(2), AudioTrackResponse(8)),
                    preferredAudioIndex = 2,
                    hlsAudioSelection = true
                )
            }
            val tail = credits.copy(endSeconds = 120.0)
            hls.markersHandler = { PlaybackMarkersResponse(listOf(chapter, tail)) }
            val vm = createTvPlaybackViewModel(context, hls, session, engine, ticker)
            vm.loadAndAwaitPrepare(engine, "Episode")
            val ready = vm.emitReadyAndAwaitState(engine)
            vm.switchAudio(ready.nativeOptions.single { it.serverAudioIndex == 8L })
            vm.emitReadyAndAwaitState(engine)
            assertEquals(0, vm.uiState.value.markers.currentChapter)
            engine.positionMs = 30_000
            ticker.tick()
            vm.selectMarker(tail)
            assertEquals(listOf(89_500L), engine.seekCalls)
            assertEquals(2, hls.startHlsRequests.size)
            vm.togglePlayPause()
            vm.selectMarker(chapter)
            assertEquals(listOf(30.0, 30.0, 10.25), hls.startHlsRequests.map { it.startSeconds })
            assertEquals(listOf(2L, 8L, 8L), hls.startHlsRequests.map { it.audioIndex })
            assertEquals(2, hls.endHlsRequests.size)
            assertEquals(false, engine.prepares.last().playWhenReady)
            vm.close()
        }

    @Test
    fun `pending analysis pauses in background and stops after completion`() = runTest {
        var calls = 0
        gateway.markersHandler = {
            if (++calls == 1) {
                PlaybackMarkersResponse(emptyList(), PlaybackMarkerAnalysisState.Pending)
            } else {
                response
            }
        }
        player.loadAndAwaitPrepare(engine, "Movie")
        engine.emit(PlaybackEngineEvent.Ready)
        testScheduler.runCurrent()
        assertEquals(1, calls)
        player.onBackground()
        testScheduler.advanceTimeBy(PlaybackMarkerPolling.INTERVAL_MS * 2)
        assertEquals(1, calls)
        player.onForeground()
        engine.emit(PlaybackEngineEvent.Ready)
        testScheduler.advanceTimeBy(PlaybackMarkerPolling.INTERVAL_MS * 2)
        assertEquals(2, calls)
        assertEquals(chapter, player.uiState.value.markers.chapters.single())
        player.close()
    }

    @Test
    fun `pending refresh retains chapter actions until replacement and rejects stale presses`() =
        runTest {
            var calls = 0
            gateway.markersHandler = {
                if (++calls == 1) {
                    PlaybackMarkersResponse(listOf(chapter), PlaybackMarkerAnalysisState.Pending)
                } else {
                    PlaybackMarkersResponse(listOf(chapter.copy(), credits))
                }
            }
            player.loadAndAwaitPrepare(engine, "First")
            engine.emit(PlaybackEngineEvent.Ready)
            testScheduler.runCurrent()
            val first = player.uiState.value.markers.chapters.single()
            testScheduler.advanceTimeBy(PlaybackMarkerPolling.INTERVAL_MS + 1L)
            assertEquals(2, calls)
            player.selectMarker(first)
            assertEquals(listOf(10_250L), engine.seekCalls)
            player.load("item-2", "Second")
            player.emitReadyAndAwaitState(engine)
            player.selectMarker(first)
            assertEquals(listOf(10_250L), engine.seekCalls)
            player.selectMarker(player.uiState.value.markers.chapters.single())
            assertEquals(listOf(10_250L, 10_250L), engine.seekCalls)
            player.close()
        }

    @Test
    fun `older server and disabled marker service never block playback`() = runTest {
        for (status in listOf(404, 503)) {
            gateway.markersHandler = { throw MarinerError.Server(status) }
            player.load("item-$status", "Movie")
            player.emitReadyAndAwaitState(engine)
            assertTrue(player.uiState.value.markers.chapters.isEmpty())
            assertNull(player.uiState.value.markers.skip)
        }
        player.close()
    }

    @Test
    fun `late result cannot replace another item or expire a replacement session`() = runTest {
        val late = CompletableDeferred<PlaybackMarkersResponse>()
        val expired = CompletableDeferred<PlaybackMarkersResponse>()
        gateway.markersHandler = {
            withContext(NonCancellable) {
                if (it == "item-1") late.await() else expired.await()
            }
        }
        player.loadAndAwaitPrepare(engine, "First")
        player.emitReadyAndAwaitState(engine)
        player.load("item-2", "Second")
        player.emitReadyAndAwaitState(engine)
        late.complete(response)
        assertTrue(player.uiState.value.markers.chapters.isEmpty())
        session.sessionState.value = testTvSession(userId = "new")
        expired.completeExceptionally(MarinerError.Unauthorized())
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(TvPlaybackUiPhase.Idle, player.uiState.value.phase)
        player.close()
    }

    @Test
    fun `current unauthorized marker fetch expires once and releases playback`() = runTest {
        gateway.markersHandler = { throw MarinerError.Unauthorized() }
        player.loadAndAwaitPrepare(engine, "Movie")
        engine.emit(PlaybackEngineEvent.Ready)
        awaitTvCondition { session.unauthorizedCalls == 1 }
        assertEquals(1, engine.releaseCount)
        assertNull(session.session.value)
        player.close()
    }
}

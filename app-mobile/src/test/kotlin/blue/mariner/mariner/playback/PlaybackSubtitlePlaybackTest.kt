package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackSubtitlePlaybackTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun vtt(start: String, end: String, text: String): String =
        "WEBVTT\n\n$start --> $end\n$text\n"

    @Test
    fun `online direct playback selects servable track without side loaded configs`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "en",
                    language = "en",
                    title = "English",
                    isDefault = true
                ),
                samplePlaybackSubtitleTrack(id = "fr", language = "fr", title = "French")
            )
        }
        gateway.subtitleVttFetchHandler = { call ->
            SubtitleVttFetchResult.Success(
                vtt("00:00:00.000", "00:00:10.000", "Hello ${call.trackId}")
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
        val state = viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready &&
                it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                it.extras.subtitleOverlayText != null
        }
        assertTrue(state.extras.available)
        assertEquals("en", state.extras.selectedSubtitleId)
        assertFalse(state.extras.offSubtitleSelected)
        assertNull(state.extras.forcedSubtitleLabel)
        val options = (state.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
        assertEquals(listOf("en", "fr"), options.map { it.id })
        assertTrue(options.first().selected)
        assertTrue(options.all { it.selectable })
        assertTrue(engine.prepares.single().request.subtitleConfigurations.isEmpty())
        assertEquals("Hello en", state.extras.subtitleOverlayText)
        assertEquals("en", gateway.subtitleVttFetchRequests.single().trackId)
        assertEquals(
            testPlaybackTiming.subtitleVttMaxBytes,
            gateway.subtitleVttFetchRequests.single().maxBytes
        )
        assertEquals(listOf("item-1"), gateway.subtitlesRequests)
        viewModel.close()
    }

    @Test
    fun `selecting another servable track switches overlay without restart and off clears it`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.subtitlesHandler = {
                listOf(
                    samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
                    samplePlaybackSubtitleTrack(id = "fr", language = "fr")
                )
            }
            gateway.subtitleVttFetchHandler = { call ->
                SubtitleVttFetchResult.Success(
                    vtt("00:00:00.000", "00:01:00.000", "Track ${call.trackId}")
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
                it.phase == PlaybackUiPhase.Ready && it.extras.subtitleOverlayText == "Track en"
            }
            engine.positionMs = 40_000L

            viewModel.selectSubtitle("fr")
            val french = viewModel.uiState.awaitState {
                it.extras.selectedSubtitleId == "fr" && it.extras.subtitleOverlayText == "Track fr"
            }
            assertFalse(french.extras.offSubtitleSelected)
            assertEquals(1, engine.prepares.size)
            assertEquals(listOf("en", "fr"), gateway.subtitleVttFetchRequests.map { it.trackId })

            engine.positionMs = 5_000L
            ticker.tick()
            viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "Track fr" }

            viewModel.selectSubtitle(null)
            val off = viewModel.uiState.awaitState {
                it.extras.offSubtitleSelected && it.extras.subtitleOverlayText == null
            }
            assertNull(off.extras.selectedSubtitleId)
            assertEquals(1, engine.prepares.size)
            assertEquals(1, gateway.subtitlesRequests.size)
            viewModel.close()
        }

    @Test
    fun `forced track renders while off but off is the selected choice with forced note`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.subtitlesHandler = {
                listOf(
                    samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
                    samplePlaybackSubtitleTrack(
                        id = "forced",
                        language = "en",
                        title = "Forced",
                        forced = true
                    )
                )
            }
            gateway.subtitleVttFetchHandler = { call ->
                SubtitleVttFetchResult.Success(
                    vtt("00:00:00.000", "00:01:00.000", "Cue ${call.trackId}")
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
                it.phase == PlaybackUiPhase.Ready && it.extras.subtitleOverlayText == "Cue en"
            }

            viewModel.selectSubtitle(null)
            val off = viewModel.uiState.awaitState {
                it.extras.offSubtitleSelected && it.extras.subtitleOverlayText == "Cue forced"
            }
            assertNull(off.extras.selectedSubtitleId)
            assertEquals("forced", off.extras.effectiveSubtitleId)
            assertEquals("Forced", off.extras.forcedSubtitleLabel)
            val options = (off.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
            assertTrue(options.none { it.selected })
            assertEquals(1, engine.prepares.size)
            viewModel.close()
        }

    @Test
    fun `auto falls back to forced servable track while showing off selected`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "forced",
                    language = "zz",
                    title = "Forced",
                    forced = true
                )
            )
        }
        gateway.subtitleVttFetchHandler = {
            SubtitleVttFetchResult.Success(
                vtt("00:00:00.000", "00:01:00.000", "Forced cue")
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
        val state = viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.subtitleOverlayText == "Forced cue"
        }
        assertTrue(state.extras.offSubtitleSelected)
        assertNull(state.extras.selectedSubtitleId)
        assertEquals("forced", state.extras.effectiveSubtitleId)
        assertEquals("Forced", state.extras.forcedSubtitleLabel)
        assertTrue(
            (state.extras.subtitles as PlaybackSubtitlesUi.Loaded).options.none { it.selected }
        )
        viewModel.close()
    }

    @Test
    fun `hls subtitle overlay uses content offset from hls start anchor`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 100.0, durationSeconds = 300.0)
        }
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
        }
        gateway.subtitleVttFetchHandler = {
            SubtitleVttFetchResult.Success(
                vtt("00:01:50.000", "00:02:10.000", "At content 115")
            )
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-${gateway.startHlsRequests.size}" +
                    "/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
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
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(100.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 15_000L
        ticker.tick()
        val state = viewModel.uiState.awaitState {
            it.extras.subtitleOverlayText == "At content 115"
        }
        assertEquals(115_000L, state.positionMs)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `parked hls overlay uses parked content time across anchor and parked seek`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 100.0, durationSeconds = 300.0)
        }
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
        }
        gateway.subtitleVttFetchHandler = {
            SubtitleVttFetchResult.Success(
                """WEBVTT

00:01:50.000 --> 00:02:10.000
At content 115

00:02:20.000 --> 00:03:00.000
At content 150
"""
            )
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-${gateway.startHlsRequests.size}" +
                    "/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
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
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(100.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 15_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "At content 115" }

        viewModel.onBackground()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        val parked = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(115_000L, parked.positionMs)
        assertEquals("At content 115", parked.extras.subtitleOverlayText)

        viewModel.seekTo(150_000L)
        val parkedSeek = viewModel.uiState.awaitState {
            it.positionMs == 150_000L && it.extras.subtitleOverlayText == "At content 150"
        }
        assertEquals(PlaybackUiPhase.Ready, parkedSeek.phase)
        assertTrue(engine.seekCalls.isEmpty())
        assertEquals(1, gateway.startHlsRequests.size)
        viewModel.close()
    }

    @Test
    fun `hls reanchor recomputes overlay content offset without shifting cues`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 100.0, durationSeconds = 300.0)
        }
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
        }
        var fetchCount = 0
        gateway.subtitleVttFetchHandler = {
            fetchCount += 1
            SubtitleVttFetchResult.Success(
                """WEBVTT

00:01:45.000 --> 00:02:05.000
Early cue

00:03:23.000 --> 00:03:28.000
Reanchor cue
"""
            )
        }
        gateway.startHlsHandler = { request ->
            HlsSessionResponse(
                sessionId = "hls-session-${gateway.startHlsRequests.size}",
                masterPlaylistUrl = "/api/v1/hls/session-${gateway.startHlsRequests.size}" +
                    "/master.m3u8",
                activeTiers = listOf("720p"),
                durationSeconds = 300.0,
                startSeconds = request.startSeconds ?: 0.0,
                deliveredMode = "sdr_tone_mapped"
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
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 15_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "Early cue" }

        engine.seekableEndMs = 20_000L
        viewModel.seekTo(200_000L)
        awaitCondition { engine.prepares.size == 2 }
        assertEquals(200.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 5_000L
        ticker.tick()
        val reanchored = viewModel.uiState.awaitState {
            it.extras.subtitleOverlayText == "Reanchor cue"
        }
        assertEquals(205_000L, reanchored.positionMs)
        assertEquals(1, fetchCount)
        viewModel.close()
    }

    @Test
    fun `burn in only track on hls restarts session with subtitle track id`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.subtitleVttFetchHandler = {
            SubtitleVttFetchResult.Success(vtt("00:00:10.000", "00:00:20.000", "Text only"))
        }
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(id = "text", language = "fr"),
                samplePlaybackSubtitleTrack(
                    id = "pgs",
                    language = "en",
                    title = "PGS",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(null, gateway.startHlsRequests.single().subtitleTrackId)
        engine.emit(PlaybackEngineEvent.Ready)
        val initial = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        val option = (initial.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
            .single { it.id == "pgs" }
        assertTrue(option.selectable)
        assertTrue(option.burnable)
        assertFalse(option.selected)

        viewModel.selectSubtitle("pgs")
        awaitCondition { gateway.startHlsRequests.size == 2 && engine.prepares.size == 2 }

        assertEquals("pgs", gateway.startHlsRequests[1].subtitleTrackId)
        assertTrue(gateway.hlsSubtitleConfigurations.last().isEmpty())
        engine.emit(PlaybackEngineEvent.Ready)
        val selected = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals("pgs", selected.extras.selectedSubtitleId)
        assertFalse(selected.extras.offSubtitleSelected)
        assertNull(selected.extras.forcedSubtitleLabel)

        engine.positionMs = 15_000L
        viewModel.selectSubtitle(null)
        awaitCondition { gateway.startHlsRequests.size == 3 && engine.prepares.size == 3 }
        assertNull(gateway.startHlsRequests.last().subtitleTrackId)
        assertEquals(15.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertTrue(viewModel.uiState.value.extras.offSubtitleSelected)

        viewModel.selectSubtitle("pgs")
        awaitCondition { engine.prepares.size == 4 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.selectSubtitle("text")
        awaitCondition { engine.prepares.size == 5 }
        assertNull(gateway.startHlsRequests.last().subtitleTrackId)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "Text only" }
        viewModel.close()
    }

    @Test
    fun `burn in only track is unavailable on direct playback and cannot restart`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "pgs",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Direct")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        val ready = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        val option = (ready.extras.subtitles as PlaybackSubtitlesUi.Loaded).options.single()
        assertFalse(option.selectable)
        assertEquals(
            PlaybackSubtitleUnavailableReason.BurnInRequiresHls,
            option.unavailableReason
        )

        viewModel.selectSubtitle("pgs")
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(1, engine.prepares.size)
        assertNull(viewModel.uiState.value.extras.selectedSubtitleId)
        assertTrue(viewModel.uiState.value.extras.offSubtitleSelected)
        viewModel.close()
    }

    @Test
    fun `burn in selection during loading queues and restarts at most once when ready`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "pgs-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                ),
                samplePlaybackSubtitleTrack(
                    id = "pgs-2",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        viewModel.uiState.awaitState {
            it.extras.subtitles is PlaybackSubtitlesUi.Loaded
        }
        viewModel.selectSubtitle("pgs-1")
        viewModel.selectSubtitle("pgs-2")
        assertEquals(1, engine.prepares.size)
        assertNull(gateway.startHlsRequests.single().subtitleTrackId)
        val pending = viewModel.uiState.value
        assertTrue(pending.extras.pendingSubtitleSelection)
        assertEquals("pgs-2", pending.extras.selectedSubtitleId)

        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition {
            engine.prepares.size == 2 && gateway.startHlsRequests.size == 2
        }
        assertEquals("pgs-2", gateway.startHlsRequests.last().subtitleTrackId)
        viewModel.selectSubtitle(null)
        assertTrue(viewModel.uiState.value.extras.pendingSubtitleSelection)
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { engine.prepares.size == 3 }
        assertNull(gateway.startHlsRequests.last().subtitleTrackId)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && !it.extras.pendingSubtitleSelection
        }
        assertEquals(3, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `slow background subtitle discovery does not block playback and applies when ready`() =
        runTest {
            val gateway = FakePlaybackGateway()
            val deferred =
                CompletableDeferred<List<PlaybackSubtitleTrack>>()
            gateway.subtitlesHandler = { deferred.await() }
            gateway.subtitleVttFetchHandler = {
                SubtitleVttFetchResult.Success(vtt("00:00:00.000", "00:01:00.000", "Late cue"))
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
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            assertTrue(viewModel.uiState.value.extras.subtitles is PlaybackSubtitlesUi.Loading)
            assertTrue(viewModel.uiState.value.extras.subtitleOverlayText == null)

            deferred.complete(
                listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
            )
            val state = viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready &&
                    it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                    it.extras.subtitleOverlayText == "Late cue"
            }
            assertEquals("en", state.extras.selectedSubtitleId)
            engine.positionMs = 5_000L
            ticker.tick()
            viewModel.uiState.awaitState { it.extras.subtitleOverlayText == "Late cue" }
            viewModel.close()
        }

    @Test
    fun `subtitle load failure does not block playback and explicit retry applies`() = runTest {
        val gateway = FakePlaybackGateway()
        var attempts = 0
        gateway.subtitlesHandler = {
            attempts += 1
            if (attempts == 1) throw MarinerError.Network(IOException("offline"))
            listOf(
                samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true)
            )
        }
        gateway.subtitleVttFetchHandler = {
            SubtitleVttFetchResult.Success(vtt("00:00:00.000", "00:01:00.000", "Retried cue"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        val failed = viewModel.uiState.awaitState {
            it.extras.subtitles is PlaybackSubtitlesUi.Error
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            (failed.extras.subtitles as PlaybackSubtitlesUi.Error).message
        )
        assertTrue(engine.prepares.single().request.subtitleConfigurations.isEmpty())
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.reloadSubtitles()
        val loaded = viewModel.uiState.awaitState {
            it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                it.extras.subtitleOverlayText == "Retried cue"
        }
        assertEquals("en", loaded.extras.selectedSubtitleId)
        assertEquals(2, attempts)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `subtitle vtt failure is explicit and fallback off safely`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
        }
        gateway.subtitleVttFetchHandler = { SubtitleVttFetchResult.UnsupportedContentType }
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
            it.phase == PlaybackUiPhase.Ready && it.extras.subtitleFileError != null
        }
        assertEquals(
            context.getString(R.string.playback_subtitlesFileFailed),
            state.extras.subtitleFileError
        )
        assertNull(state.extras.subtitleOverlayText)
        assertEquals(PlaybackUiPhase.Ready, state.phase)
        viewModel.close()
    }

    @Test
    fun `subtitle discovery unauthorized routes session expiry safely`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition {
            session.unauthorizedCalls == 1 && viewModel.uiState.value.phase == PlaybackUiPhase.Idle
        }
        assertNull(session.session.value)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        viewModel.close()
    }

    @Test
    fun `unauthorized subtitle media request during selection never throws and expires safely`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.subtitlesHandler = {
                listOf(samplePlaybackSubtitleTrack(id = "fr", language = "zz", title = "French"))
            }
            gateway.subtitleMediaRequestHandler = { _, _ ->
                throw MarinerError.Unauthorized()
            }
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
            viewModel.uiState.awaitState {
                it.extras.subtitles is PlaybackSubtitlesUi.Loaded
            }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            viewModel.selectSubtitle("fr")
            awaitCondition { session.unauthorizedCalls == 1 }
            assertNull(session.session.value)
            assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
            assertNull(viewModel.uiState.value.extras.subtitleOverlayText)
            viewModel.close()
        }

    @Test
    fun `selecting track during ended or failed phase does not pretend to apply`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
                samplePlaybackSubtitleTrack(id = "fr", language = "fr")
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
            it.phase == PlaybackUiPhase.Ready && it.extras.subtitles is PlaybackSubtitlesUi.Loaded
        }
        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }

        viewModel.selectSubtitle("fr")
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals("en", viewModel.uiState.value.extras.selectedSubtitleId)
        assertEquals(1, engine.prepares.size)
        viewModel.close()
    }

    @Test
    fun `item change clears subtitle selection cues and refetches for new item`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = { itemId ->
            listOf(samplePlaybackSubtitleTrack(id = "en", itemId = itemId, isDefault = true))
        }
        gateway.subtitleVttFetchHandler = { call ->
            SubtitleVttFetchResult.Success(
                vtt("00:00:00.000", "00:01:00.000", "Cue ${call.itemId}")
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "One")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.subtitleOverlayText == "Cue item-1"
        }
        viewModel.selectSubtitle(null)
        viewModel.uiState.awaitState { it.extras.offSubtitleSelected }

        viewModel.load("item-2", "Two")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        val state = viewModel.uiState.awaitState {
            it.itemId == "item-2" &&
                it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                it.extras.subtitleOverlayText == "Cue item-2"
        }
        assertEquals("en", state.extras.selectedSubtitleId)
        assertFalse(state.extras.offSubtitleSelected)
        viewModel.close()
    }

    @Test
    fun `local playback starts with zero extras requests and hides extras`() = runTest {
        val file = Files.createTempFile("local-extras", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.subtitlesHandler = { error("subtitles must not be requested offline") }
            gateway.markersHandler = { error("markers must not be requested offline") }
            gateway.trickplayHandler = { error("trickplay must not be requested offline") }
            gateway.nextUpHandler = { error("next-up must not be requested offline") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )

            viewModel.load("item-1", "Offline")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            val ready = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            assertTrue(ready.isLocal)
            assertFalse(ready.extras.available)
            assertEquals(PlaybackSubtitlesUi.Unavailable, ready.extras.subtitles)
            assertEquals(PlaybackChaptersUi.Unavailable, ready.extras.chapters)
            assertNull(ready.extras.nextUp)
            assertFalse(ready.extras.trickplayAvailable)
            assertTrue(gateway.subtitlesRequests.isEmpty())
            assertTrue(gateway.subtitleVttFetchRequests.isEmpty())
            assertTrue(gateway.markersRequests.isEmpty())
            assertTrue(gateway.trickplayRequests.isEmpty())
            assertTrue(gateway.nextUpRequests.isEmpty())
            assertTrue(engine.prepares.single().request.subtitleConfigurations.isEmpty())
            viewModel.close()
        } finally {
            file.delete()
        }
    }
}

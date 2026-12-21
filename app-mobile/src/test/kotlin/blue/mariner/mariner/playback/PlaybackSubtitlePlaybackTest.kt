package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.testing.MainDispatcherRule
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
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `online direct playback auto selects servable track and attaches scoped webvtt config`() =
        runTest {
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
            val engine = FakePlaybackEngine()
            val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)

            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }

            val request = engine.prepares.single().request
            assertEquals(listOf("item-1"), gateway.subtitlesRequests)
            val configuration = request.subtitleConfigurations.single()
            assertEquals("en", configuration.id)
            assertEquals("text/vtt", configuration.mimeType)
            assertEquals("en", configuration.language)
            assertEquals(
                "https://media.example.com/api/v1/items/item-1/subtitles/en",
                configuration.uri
            )
            assertTrue(
                configuration.selectionFlags and
                    PlaybackSubtitleConfiguration.SELECTION_FLAG_DEFAULT != 0
            )
            val state = viewModel.uiState.awaitState {
                it.extras.subtitles is PlaybackSubtitlesUi.Loaded
            }
            assertTrue(state.extras.available)
            assertEquals("en", state.extras.selectedSubtitleId)
            assertFalse(state.extras.offSubtitleSelected)
            val options = (state.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
            assertEquals(listOf("en", "fr"), options.map { it.id })
            assertTrue(options.first().selected)
            assertTrue(options.all { it.selectable })
            viewModel.close()
        }

    @Test
    fun `selecting another track or off restarts direct playback at current position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
                samplePlaybackSubtitleTrack(id = "fr", language = "fr")
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 40_000L

        viewModel.selectSubtitle("fr")
        awaitCondition { engine.prepares.size == 2 }
        val second = engine.prepares[1]
        assertEquals("fr", second.request.subtitleConfigurations.single().id)
        assertEquals(40_000L, second.startPositionMs)
        assertEquals(40.0, gateway.directStartSeconds.last() ?: 0.0, 0.0)
        assertEquals(listOf("item-1"), gateway.subtitlesRequests)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.selectSubtitle(null)
        awaitCondition { engine.prepares.size == 3 }
        val third = engine.prepares[2]
        assertTrue(third.request.subtitleConfigurations.isEmpty())
        engine.emit(PlaybackEngineEvent.Ready)
        assertNull(
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                .extras.selectedSubtitleId
        )
        assertTrue(viewModel.uiState.value.extras.offSubtitleSelected)
        assertEquals(1, gateway.subtitlesRequests.size)
        viewModel.close()
    }

    @Test
    fun `forced track remains active when explicit off is chosen`() = runTest {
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
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        viewModel.selectSubtitle(null)
        awaitCondition { engine.prepares.size == 2 }
        assertEquals("forced", engine.prepares[1].request.subtitleConfigurations.single().id)
        engine.emit(PlaybackEngineEvent.Ready)
        assertEquals(
            "forced",
            viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready
            }.extras.selectedSubtitleId
        )
        viewModel.close()
    }

    @Test
    fun `burn in only track on hls restarts session with subtitle track id`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        gateway.subtitlesHandler = {
            listOf(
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
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(null, gateway.startHlsRequests.single().subtitleTrackId)
        engine.emit(PlaybackEngineEvent.Ready)
        val initial = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        val option = (initial.extras.subtitles as PlaybackSubtitlesUi.Loaded).options.single()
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
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)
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
        viewModel.close()
    }

    @Test
    fun `subtitle load failure does not block playback and exposes localized error`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = { throw MarinerError.Network(IOException("offline")) }
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        val state = viewModel.uiState.awaitState {
            it.extras.subtitles is PlaybackSubtitlesUi.Error
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            (state.extras.subtitles as PlaybackSubtitlesUi.Error).message
        )
        assertTrue(engine.prepares.single().request.subtitleConfigurations.isEmpty())
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
    }

    @Test
    fun `subtitle load timeout does not block playback and can be retried`() = runTest {
        val gateway = FakePlaybackGateway()
        var attempts = 0
        gateway.subtitlesHandler = {
            attempts += 1
            if (attempts == 1) {
                CompletableDeferred<Unit>().await()
                emptyList()
            } else {
                listOf(samplePlaybackSubtitleTrack(id = "en", language = "en"))
            }
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(extrasLoadTimeoutMs = 30L)
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        val timedOut = viewModel.uiState.awaitState {
            it.extras.subtitles is PlaybackSubtitlesUi.Error
        }
        assertEquals(
            context.getString(R.string.errors_timeout),
            (timedOut.extras.subtitles as PlaybackSubtitlesUi.Error).message
        )

        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.reloadSubtitles()
        awaitCondition { attempts == 2 && engine.prepares.size == 2 }
        assertEquals(
            "en",
            engine.prepares[1].request.subtitleConfigurations.single().id
        )
        viewModel.close()
    }

    @Test
    fun `subtitle unauthorized routes session expiry without preparing playback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { session.unauthorizedCalls == 1 }

        assertNull(session.session.value)
        assertTrue(engine.prepares.isEmpty())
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
            val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)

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

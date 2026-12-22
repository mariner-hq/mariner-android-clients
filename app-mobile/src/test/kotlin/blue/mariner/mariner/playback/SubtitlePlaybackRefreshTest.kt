package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.subtitles.SubtitleManagementViewModel
import blue.mariner.mariner.subtitles.SubtitleTracksState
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
class SubtitlePlaybackRefreshTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `download and delete from management refresh active playback tracks and selection`() =
        runTest {
            val gateway = FakePlaybackGateway()
            val session = FakeSessionGateway()
            var tracks =
                listOf(samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true))
            gateway.subtitlesHandler = { tracks }
            gateway.subtitleVttFetchHandler = { call ->
                SubtitleVttFetchResult.Success(
                    "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nCue ${call.trackId}\n"
                )
            }
            gateway.downloadSubtitleHandler = { itemId, _ ->
                val downloaded = samplePlaybackSubtitleTrack(
                    id = "downloaded-1",
                    itemId = itemId,
                    language = "fr",
                    title = "French",
                    source = "downloaded"
                )
                tracks = tracks + downloaded
                downloaded
            }
            gateway.deleteSubtitleHandler = { _, trackId ->
                tracks = tracks.filterNot { it.id == trackId }
            }
            val engine = FakePlaybackEngine()
            val playback = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                session = session,
                engine = engine
            )
            playback.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            playback.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready &&
                    it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                    it.extras.subtitleOverlayText == "Cue en"
            }
            val initialOptions =
                (playback.uiState.value.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
            assertEquals(listOf("en"), initialOptions.map { it.id })
            assertEquals("en", playback.uiState.value.extras.selectedSubtitleId)

            val management = SubtitleManagementViewModel(
                playbackGateway = gateway,
                sessionGateway = session,
                errorMessages = MarinerErrorMessages(context)
            )
            management.load("item-1", "Arrival")
            management.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
            management.download(sampleCandidate())
            management.uiState.awaitState { state ->
                val loaded = state.tracks as? SubtitleTracksState.Loaded
                loaded?.tracks?.size == 2 && state.downloadingCandidateKey == null
            }
            val afterDownload = playback.uiState.awaitState { state ->
                val loaded = state.extras.subtitles as? PlaybackSubtitlesUi.Loaded
                loaded?.options?.size == 2
            }
            assertEquals("en", afterDownload.extras.selectedSubtitleId)
            assertFalse(afterDownload.extras.offSubtitleSelected)
            assertTrue(
                (afterDownload.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
                    .any { it.id == "downloaded-1" && it.downloaded }
            )

            playback.selectSubtitle("downloaded-1")
            playback.uiState.awaitState {
                it.extras.selectedSubtitleId == "downloaded-1" &&
                    it.extras.subtitleOverlayText == "Cue downloaded-1"
            }

            val downloadedUi = (management.uiState.value.tracks as SubtitleTracksState.Loaded)
                .tracks.first { it.id == "downloaded-1" }
            management.requestDelete(downloadedUi)
            management.confirmDelete()
            management.uiState.awaitState { state ->
                (state.tracks as? SubtitleTracksState.Loaded)?.tracks?.size == 1 &&
                    state.deletingTrackId == null
            }
            withContext(Dispatchers.Default) { delay(30L) }
            val afterDelete = playback.uiState.awaitState { state ->
                val loaded = state.extras.subtitles as? PlaybackSubtitlesUi.Loaded
                loaded?.options?.size == 1
            }
            assertEquals(
                listOf("en"),
                (afterDelete.extras.subtitles as PlaybackSubtitlesUi.Loaded).options.map {
                    it.id
                }
            )
            assertEquals("en", afterDelete.extras.selectedSubtitleId)
            assertTrue(afterDelete.extras.subtitleOverlayText == "Cue en")
            assertNull(
                (afterDelete.extras.subtitles as PlaybackSubtitlesUi.Loaded).options
                    .firstOrNull { it.id == "downloaded-1" }
            )
            playback.close()
        }

    @Test
    fun `same item load on return refreshes tracks and preserves valid selection`() = runTest {
        val gateway = FakePlaybackGateway()
        var tracks = listOf(
            samplePlaybackSubtitleTrack(id = "en", language = "en", isDefault = true),
            samplePlaybackSubtitleTrack(id = "fr", language = "fr")
        )
        gateway.subtitlesHandler = { tracks }
        gateway.subtitleVttFetchHandler = { call ->
            SubtitleVttFetchResult.Success(
                "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nCue ${call.trackId}\n"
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
            it.extras.subtitles is PlaybackSubtitlesUi.Loaded &&
                it.extras.subtitleOverlayText == "Cue en"
        }
        viewModel.selectSubtitle("fr")
        viewModel.uiState.awaitState {
            it.extras.selectedSubtitleId == "fr" && it.extras.subtitleOverlayText == "Cue fr"
        }
        assertTrue(viewModel.uiState.value.extras.subtitles is PlaybackSubtitlesUi.Loaded)
        tracks = tracks.filterNot { it.id == "fr" } + samplePlaybackSubtitleTrack(
            id = "de",
            language = "de",
            title = "German"
        )
        val requestsBefore = gateway.subtitlesRequests.size

        viewModel.load("item-1", "Arrival")
        val refreshed = viewModel.uiState.awaitState { state ->
            val loaded = state.extras.subtitles as? PlaybackSubtitlesUi.Loaded
            loaded?.options?.map { it.id } == listOf("en", "de") &&
                state.extras.subtitleOverlayText == "Cue en"
        }
        assertTrue(gateway.subtitlesRequests.size > requestsBefore)
        assertEquals("en", refreshed.extras.selectedSubtitleId)
        assertEquals("Cue en", refreshed.extras.subtitleOverlayText)
        viewModel.close()
        withContext(Dispatchers.Default) { delay(50L) }
    }
}

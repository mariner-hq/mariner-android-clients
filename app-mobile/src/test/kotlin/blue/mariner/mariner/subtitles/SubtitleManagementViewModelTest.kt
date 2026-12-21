package blue.mariner.mariner.subtitles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.FakePlaybackGateway
import blue.mariner.mariner.playback.awaitCondition
import blue.mariner.mariner.playback.sampleCandidate
import blue.mariner.mariner.playback.samplePlaybackSubtitleTrack
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SubtitleManagementViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun viewModel(
        gateway: FakePlaybackGateway,
        session: FakeSessionGateway = FakeSessionGateway()
    ): SubtitleManagementViewModel = SubtitleManagementViewModel(
        playbackGateway = gateway,
        sessionGateway = session,
        errorMessages = MarinerErrorMessages(context)
    )

    @Test
    fun `load maps tracks metadata availability and supports retry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "en",
                    language = "en",
                    title = "English",
                    isDefault = true,
                    forced = true,
                    hearingImpaired = true
                ),
                samplePlaybackSubtitleTrack(
                    id = "downloaded",
                    source = "downloaded",
                    format = "srt",
                    servable = true,
                    language = "fr"
                ),
                samplePlaybackSubtitleTrack(
                    id = "pgs",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                ),
                samplePlaybackSubtitleTrack(
                    id = "dvb",
                    format = "dvb_subtitle",
                    servable = false,
                    burnable = false
                )
            )
        }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        val loaded = model.uiState.awaitState {
            it.tracks is SubtitleTracksState.Loaded
        }
        val tracks = (loaded.tracks as SubtitleTracksState.Loaded).tracks
        assertEquals(4, tracks.size)
        assertTrue(tracks[0].isDefault)
        assertTrue(tracks[0].forced)
        assertTrue(tracks[0].hearingImpaired)
        assertEquals(SubtitleAvailabilityUi.Servable, tracks[0].availability)
        assertTrue(tracks[1].downloaded)
        assertEquals(SubtitleAvailabilityUi.Servable, tracks[1].availability)
        assertFalse(tracks[2].downloaded)
        assertEquals(SubtitleAvailabilityUi.BurnIn, tracks[2].availability)
        assertEquals(SubtitleAvailabilityUi.Unsupported, tracks[3].availability)
        assertEquals(listOf("item-1"), gateway.subtitlesRequests)
        assertEquals("Arrival", loaded.title)

        gateway.subtitlesHandler = { emptyList() }
        val emptyModel = viewModel(gateway)
        emptyModel.load("item-2", "Empty")
        val empty = emptyModel.uiState.awaitState {
            it.tracks is SubtitleTracksState.Loaded
        }
        assertTrue((empty.tracks as SubtitleTracksState.Loaded).tracks.isEmpty())

        var attempts = 0
        gateway.subtitlesHandler = {
            attempts += 1
            if (attempts == 1) throw MarinerError.Network(IOException("offline"))
            listOf(samplePlaybackSubtitleTrack(id = "en"))
        }
        val retryModel = viewModel(gateway)
        retryModel.load("item-3", "Retry")
        val error = retryModel.uiState.awaitState {
            it.tracks is SubtitleTracksState.Error
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            (error.tracks as SubtitleTracksState.Error).message
        )
        retryModel.retryTracks()
        val recovered = retryModel.uiState.awaitState {
            it.tracks is SubtitleTracksState.Loaded
        }
        assertEquals(1, (recovered.tracks as SubtitleTracksState.Loaded).tracks.size)
    }

    @Test
    fun `provider search exposes loading results empty and error states`() = runTest {
        val gateway = FakePlaybackGateway()
        val deferred =
            CompletableDeferred<List<blue.mariner.mariner.playback.PlaybackSubtitleCandidate>>()
        gateway.searchSubtitlesHandler = { deferred.await() }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }

        model.search()
        assertEquals(SubtitleSearchState.Loading, model.uiState.value.search)
        deferred.complete(listOf(sampleCandidate(), sampleCandidate(providerFileId = "file-2")))
        val loaded = model.uiState.awaitState {
            it.search is SubtitleSearchState.Loaded
        }
        assertEquals(2, (loaded.search as SubtitleSearchState.Loaded).candidates.size)
        assertEquals(listOf("item-1"), gateway.searchSubtitlesRequests)

        gateway.searchSubtitlesHandler = { emptyList() }
        model.search()
        model.uiState.awaitState { it.search == SubtitleSearchState.Empty }

        gateway.searchSubtitlesHandler = { throw MarinerError.Network(IOException("offline")) }
        model.search()
        val error = model.uiState.awaitState { it.search is SubtitleSearchState.Error }
        assertEquals(
            context.getString(R.string.errors_offline),
            (error.search as SubtitleSearchState.Error).message
        )
        assertEquals(SubtitleTracksState.Loaded::class, model.uiState.value.tracks::class)
        assertEquals(3, gateway.searchSubtitlesRequests.size)
    }

    @Test
    fun `search unauthorized routes session expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.searchSubtitlesHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val model = viewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
        assertNull(model.uiState.value.itemId.ifEmpty { null })
    }

    @Test
    fun `preview sanitizes webvtt renders empty state and fences stale responses`() = runTest {
        val gateway = FakePlaybackGateway()
        val candidates = listOf(
            sampleCandidate(providerFileId = "file-1"),
            sampleCandidate(providerFileId = "file-2", title = "French")
        )
        gateway.searchSubtitlesHandler = { candidates }
        val firstPreview = CompletableDeferred<String>()
        var calls = 0
        gateway.previewSubtitleHandler = { _, request ->
            calls += 1
            if (request.providerFileId == "file-1") {
                firstPreview.await()
            } else {
                "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n<v>Bonjour</v>\n"
            }
        }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        model.uiState.awaitState { it.search is SubtitleSearchState.Loaded }

        model.preview(candidates[0])
        assertEquals(
            SubtitlePreviewState.Loading(candidates[0].key),
            model.uiState.value.preview
        )
        model.preview(candidates[1])
        val loaded = model.uiState.awaitState {
            it.preview is SubtitlePreviewState.Loaded
        }
        val preview = loaded.preview as SubtitlePreviewState.Loaded
        assertEquals(candidates[1].key, preview.candidateKey)
        assertEquals("Bonjour", preview.text)
        firstPreview.complete("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nStale\n")
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(
            candidates[1].key,
            (model.uiState.value.preview as SubtitlePreviewState.Loaded).candidateKey
        )
        assertEquals("Bonjour", (model.uiState.value.preview as SubtitlePreviewState.Loaded).text)
        assertEquals(2, calls)
        val request = gateway.previewSubtitleRequests.first().request
        assertEquals("opensubtitles", request.provider)
        assertEquals("file-1", request.providerFileId)

        model.closePreview()
        assertEquals(SubtitlePreviewState.Closed, model.uiState.value.preview)

        gateway.previewSubtitleHandler = { _, _ -> "   " }
        model.preview(candidates[0])
        val empty = model.uiState.awaitState { it.preview is SubtitlePreviewState.Loaded }
        assertEquals("", (empty.preview as SubtitlePreviewState.Loaded).text)

        gateway.previewSubtitleHandler = { _, _ -> throw MarinerError.Server(500) }
        model.preview(candidates[0])
        val error = model.uiState.awaitState { it.preview is SubtitlePreviewState.Error }
        val previewError = error.preview as SubtitlePreviewState.Error
        assertEquals(candidates[0].key, previewError.candidateKey)
        assertEquals(context.getString(R.string.errors_requestFailed), previewError.message)
    }

    @Test
    fun `preview unauthorized routes session expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.previewSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val model = viewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.preview(sampleCandidate())
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `download shows busy error and refreshes tracks on success`() = runTest {
        val gateway = FakePlaybackGateway()
        val candidate = sampleCandidate()
        val deferred =
            CompletableDeferred<blue.mariner.mariner.core.playback.PlaybackSubtitleTrack>()
        gateway.downloadSubtitleHandler = { _, _ -> deferred.await() }
        var trackLoads = 0
        gateway.subtitlesHandler = {
            trackLoads += 1
            if (trackLoads == 1) {
                listOf(samplePlaybackSubtitleTrack(id = "en"))
            } else {
                listOf(
                    samplePlaybackSubtitleTrack(id = "en"),
                    samplePlaybackSubtitleTrack(
                        id = "downloaded-1",
                        source = "downloaded",
                        title = "English"
                    )
                )
            }
        }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }

        model.download(candidate)
        assertEquals(candidate.key, model.uiState.value.downloadingCandidateKey)
        assertNotNull(model.uiState.value.downloadingCandidateKey)
        model.download(candidate)
        assertEquals(1, gateway.downloadSubtitleRequests.size)
        val request = gateway.downloadSubtitleRequests.single().request
        assertEquals("opensubtitles", request.provider)
        assertEquals("file-1", request.providerFileId)
        assertEquals("eng", request.language)

        deferred.complete(
            samplePlaybackSubtitleTrack(
                id = "downloaded-1",
                source = "downloaded",
                title = "English"
            )
        )
        val afterDownload = model.uiState.awaitState { state ->
            val tracks = state.tracks
            tracks is SubtitleTracksState.Loaded &&
                tracks.tracks.size == 2 &&
                state.downloadingCandidateKey == null
        }
        assertTrue(afterDownload.downloadSucceeded)
        awaitCondition { trackLoads == 2 }
        assertTrue(
            (afterDownload.tracks as SubtitleTracksState.Loaded).tracks.last().downloaded
        )

        gateway.downloadSubtitleHandler = { _, _ ->
            throw MarinerError.Network(IOException("offline"))
        }
        model.download(sampleCandidate(providerFileId = "file-2"))
        val error = model.uiState.awaitState { it.downloadError != null }
        assertEquals(context.getString(R.string.errors_offline), error.downloadError)
        assertNull(error.downloadingCandidateKey)
        assertFalse(error.downloadSucceeded)
    }

    @Test
    fun `download unauthorized routes session expiry and clears busy state`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.downloadSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val model = viewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.download(sampleCandidate())
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `delete requires confirmation and handles busy error and refresh`() = runTest {
        val gateway = FakePlaybackGateway()
        var trackLoads = 0
        gateway.subtitlesHandler = {
            trackLoads += 1
            if (trackLoads == 1) {
                listOf(
                    samplePlaybackSubtitleTrack(id = "embedded", source = "embedded"),
                    samplePlaybackSubtitleTrack(id = "downloaded-1", source = "downloaded")
                )
            } else {
                listOf(samplePlaybackSubtitleTrack(id = "embedded", source = "embedded"))
            }
        }
        val gate = CompletableDeferred<Unit>()
        gateway.deleteSubtitleHandler = { _, _ -> gate.await() }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        val loaded = model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        val tracks = (loaded.tracks as SubtitleTracksState.Loaded).tracks

        model.requestDelete(tracks[0])
        assertNull(model.uiState.value.pendingDeleteTrack)
        model.requestDelete(tracks[1])
        assertEquals("downloaded-1", model.uiState.value.pendingDeleteTrack?.id)
        model.cancelDelete()
        assertNull(model.uiState.value.pendingDeleteTrack)

        model.requestDelete(tracks[1])
        model.confirmDelete()
        assertEquals("downloaded-1", model.uiState.value.deletingTrackId)
        model.requestDelete(tracks[1])
        model.confirmDelete()
        assertEquals(1, gateway.deleteSubtitleRequests.size)
        assertEquals("item-1" to "downloaded-1", gateway.deleteSubtitleRequests.single())
        gate.complete(Unit)
        val deleted = model.uiState.awaitState { state ->
            val tracks = state.tracks
            state.pendingDeleteTrack == null &&
                state.deletingTrackId == null &&
                tracks is SubtitleTracksState.Loaded &&
                tracks.tracks.size == 1
        }
        assertNull(deleted.deleteError)

        val errorTracks = (deleted.tracks as SubtitleTracksState.Loaded).tracks
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(id = "downloaded-2", source = "downloaded")
            )
        }
        model.retryTracks()
        val refreshed = model.uiState.awaitState {
            (it.tracks as? SubtitleTracksState.Loaded)?.tracks?.firstOrNull()?.id ==
                "downloaded-2"
        }
        val downloaded = (refreshed.tracks as SubtitleTracksState.Loaded).tracks.single()
        gateway.deleteSubtitleHandler =
            { _, _ -> throw MarinerError.Network(IOException("offline")) }
        model.requestDelete(downloaded)
        model.confirmDelete()
        val error = model.uiState.awaitState { it.deleteError != null }
        assertEquals(context.getString(R.string.errors_offline), error.deleteError)
        assertEquals("downloaded-2", error.pendingDeleteTrack?.id)
        assertNull(error.deletingTrackId)
        assertTrue(errorTracks.isNotEmpty())
    }

    @Test
    fun `delete unauthorized routes session expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "downloaded-1", source = "downloaded"))
        }
        gateway.deleteSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val model = viewModel(gateway, session)
        model.load("item-1", "Arrival")
        val loaded = model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        val track = (loaded.tracks as SubtitleTracksState.Loaded).tracks.single()
        model.requestDelete(track)
        model.confirmDelete()
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `account switch resets state and cancels in-flight work`() = runTest {
        val gateway = FakePlaybackGateway()
        val deferred =
            CompletableDeferred<List<blue.mariner.mariner.playback.PlaybackSubtitleCandidate>>()
        gateway.searchSubtitlesHandler = { deferred.await() }
        val session = FakeSessionGateway()
        val model = viewModel(gateway, session)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        assertEquals(SubtitleSearchState.Loading, model.uiState.value.search)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val reset = model.uiState.awaitState { it.itemId.isEmpty() }
        assertEquals(SubtitleTracksState.Loading, reset.tracks)
        deferred.complete(listOf(sampleCandidate()))
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(SubtitleSearchState.Idle, model.uiState.value.search)
        assertEquals("", model.uiState.value.title)
    }

    @Test
    fun `stale unauthorized after item switch does not expire new item session`() = runTest {
        val gateway = FakePlaybackGateway()
        val session = FakeSessionGateway()
        lateinit var model: SubtitleManagementViewModel
        model = viewModel(gateway, session)
        gateway.subtitlesHandler =
            { itemId -> listOf(samplePlaybackSubtitleTrack(id = "t-$itemId")) }
        gateway.searchSubtitlesHandler = {
            model.load("item-2", "Two")
            throw MarinerError.Unauthorized()
        }
        model.load("item-1", "One")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        withContext(Dispatchers.Default) { delay(40L) }
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.session.value)
        assertEquals("item-2", model.uiState.value.itemId)
    }

    @Test
    fun `stale unauthorized after account switch does not expire new account`() = runTest {
        val gateway = FakePlaybackGateway()
        val session = FakeSessionGateway()
        lateinit var model: SubtitleManagementViewModel
        model = viewModel(gateway, session)
        gateway.searchSubtitlesHandler = {
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            throw MarinerError.Unauthorized()
        }
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        withContext(Dispatchers.Default) { delay(40L) }
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("user-2", session.session.value?.userId)
        assertEquals("", model.uiState.value.itemId)
    }

    @Test
    fun `stale unauthorized after preview close does not expire session`() = runTest {
        val gateway = FakePlaybackGateway()
        val session = FakeSessionGateway()
        lateinit var model: SubtitleManagementViewModel
        model = viewModel(gateway, session)
        gateway.previewSubtitleHandler = { _, _ ->
            model.closePreview()
            throw MarinerError.Unauthorized()
        }
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.preview(sampleCandidate())
        withContext(Dispatchers.Default) { delay(40L) }
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.session.value)
        assertEquals(SubtitlePreviewState.Closed, model.uiState.value.preview)
    }

    @Test
    fun `subtitle backend 422 and 429 map to distinct localized messages`() = runTest {
        val gateway = FakePlaybackGateway()
        val disabled = context.getString(R.string.subtitles_errorDisabled)
        val quota = context.getString(R.string.subtitles_errorQuota)
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }

        gateway.searchSubtitlesHandler = { throw MarinerError.Server(422) }
        model.search()
        val searchError = model.uiState.awaitState { it.search is SubtitleSearchState.Error }
        assertEquals(disabled, (searchError.search as SubtitleSearchState.Error).message)

        gateway.previewSubtitleHandler = { _, _ -> throw MarinerError.Server(422) }
        model.preview(sampleCandidate())
        val previewError = model.uiState.awaitState { it.preview is SubtitlePreviewState.Error }
        assertEquals(disabled, (previewError.preview as SubtitlePreviewState.Error).message)

        gateway.downloadSubtitleHandler = { _, _ -> throw MarinerError.Server(422) }
        model.download(sampleCandidate())
        val disabledDownload = model.uiState.awaitState {
            it.downloadError == disabled && it.downloadingCandidateKey == null
        }
        assertEquals(disabled, disabledDownload.downloadError)

        gateway.downloadSubtitleHandler = { _, _ -> throw MarinerError.Server(429) }
        model.download(sampleCandidate())
        val quotaDownload = model.uiState.awaitState {
            it.downloadError == quota && it.downloadingCandidateKey == null
        }
        assertEquals(quota, quotaDownload.downloadError)
    }

    @Test
    fun `track list 422 maps to subtitle disabled message`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.subtitlesHandler = { throw MarinerError.Server(422) }
        val model = viewModel(gateway)
        model.load("item-1", "Arrival")
        val error = model.uiState.awaitState { it.tracks is SubtitleTracksState.Error }
        assertEquals(
            context.getString(R.string.subtitles_errorDisabled),
            (error.tracks as SubtitleTracksState.Error).message
        )
    }
}

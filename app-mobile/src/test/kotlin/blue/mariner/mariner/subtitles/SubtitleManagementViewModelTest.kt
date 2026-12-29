package blue.mariner.mariner.subtitles

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.playback.FakePlaybackGateway
import blue.mariner.mariner.playback.PlaybackExpiryFixture
import blue.mariner.mariner.playback.PlaybackSubtitleCandidate
import blue.mariner.mariner.playback.awaitCondition
import blue.mariner.mariner.playback.sampleCandidate
import blue.mariner.mariner.playback.samplePlaybackSubtitleTrack
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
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

    private val gateway = FakePlaybackGateway()
    private val session = FakeSessionGateway()
    private val model by lazy {
        SubtitleManagementViewModel(gateway, session, MarinerErrorMessages(context))
    }

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
    }

    private suspend fun loadTracks(): List<SubtitleTrackUi> {
        model.load("item-1", "Arrival")
        val loaded = model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        return (loaded.tracks as SubtitleTracksState.Loaded).tracks
    }

    @Test
    fun `subtitle expiry waiting at the store cannot clear a same-account replacement`() = runTest {
        val sessions = PlaybackExpiryFixture()
        val original = sessions.currentSignOutFence()
        val subtitles = SubtitleManagementViewModel(
            gateway,
            sessions,
            MarinerErrorMessages(context)
        )
        gateway.subtitlesHandler = { throw MarinerError.Unauthorized() }
        try {
            subtitles.load("item-1", "Arrival")
            assertEquals(original, sessions.dispatched.await())
            sessions.owner.relogin()
            subtitles.uiState.awaitState { it.itemId.isEmpty() }
            sessions.release.complete(Unit)

            assertFalse(sessions.expired.await())
            assertEquals(0, sessions.owner.unauthorizedCalls)
            assertEquals("user-1", sessions.session.value?.userId)
        } finally {
            sessions.release.complete(Unit)
            subtitles.viewModelScope.cancel()
        }
    }

    @Test
    fun `load maps tracks metadata availability and supports retry`() = runTest {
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
        val tracks = loadTracks()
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
        assertEquals("Arrival", model.uiState.value.title)

        gateway.subtitlesHandler = { emptyList() }
        model.load("item-2", "Empty")
        val empty = model.uiState.awaitState {
            it.tracks is SubtitleTracksState.Loaded
        }
        assertTrue((empty.tracks as SubtitleTracksState.Loaded).tracks.isEmpty())

        var attempts = 0
        gateway.subtitlesHandler = {
            attempts += 1
            if (attempts == 1) throw MarinerError.Network(IOException("offline"))
            listOf(samplePlaybackSubtitleTrack(id = "en"))
        }
        model.load("item-3", "Retry")
        val error = model.uiState.awaitState {
            it.tracks is SubtitleTracksState.Error
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            (error.tracks as SubtitleTracksState.Error).message
        )
        model.retryTracks()
        val recovered = model.uiState.awaitState {
            it.tracks is SubtitleTracksState.Loaded
        }
        assertEquals(1, (recovered.tracks as SubtitleTracksState.Loaded).tracks.size)
    }

    @Test
    fun `provider search exposes loading results empty and error states`() = runTest {
        val deferred = CompletableDeferred<List<PlaybackSubtitleCandidate>>()
        gateway.searchSubtitlesHandler = { deferred.await() }
        loadTracks()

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
        gateway.searchSubtitlesHandler = { throw MarinerError.Unauthorized() }
        loadTracks()
        model.search()
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
        assertNull(model.uiState.value.itemId.ifEmpty { null })
    }

    @Test
    fun `preview sanitizes webvtt renders empty state and fences stale responses`() = runTest {
        val candidates = listOf(
            sampleCandidate(providerFileId = "file-1"),
            sampleCandidate(providerFileId = "file-2", title = "French")
        )
        gateway.searchSubtitlesHandler = { candidates }
        val firstPreview = CompletableDeferred<String>()
        gateway.previewSubtitleHandler = { _, request ->
            if (request.providerFileId == "file-1") {
                withContext(NonCancellable) { firstPreview.await() }
            } else {
                "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n<v>Bonjour</v>\n"
            }
        }
        loadTracks()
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
        assertEquals(
            candidates[1].key,
            (model.uiState.value.preview as SubtitlePreviewState.Loaded).candidateKey
        )
        assertEquals("Bonjour", (model.uiState.value.preview as SubtitlePreviewState.Loaded).text)
        assertEquals(2, gateway.previewSubtitleRequests.size)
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
    fun `new search discards a late preview and its unauthorized response`() = runTest {
        model.load("item-1", "Arrival")
        val candidate = sampleCandidate()
        gateway.searchSubtitlesHandler = { listOf(candidate) }
        model.search()

        for (unauthorized in listOf(false, true)) {
            val response = CompletableDeferred<Unit>()
            gateway.previewSubtitleHandler = { _, _ ->
                withContext(NonCancellable) { response.await() }
                if (unauthorized) throw MarinerError.Unauthorized()
                "Stale"
            }
            model.preview(candidate)
            assertEquals(SubtitlePreviewState.Loading(candidate.key), model.uiState.value.preview)
            model.search()
            response.complete(Unit)
            assertEquals(SubtitlePreviewState.Closed, model.uiState.value.preview)
            assertEquals(0, session.unauthorizedCalls)
            assertEquals(SubtitleSearchState.Loaded(listOf(candidate)), model.uiState.value.search)
        }
    }

    @Test
    fun `preview unauthorized routes session expiry`() = runTest {
        gateway.previewSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        loadTracks()
        model.preview(sampleCandidate())
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `download shows busy error and refreshes tracks on success`() = runTest {
        val candidate = sampleCandidate()
        val deferred = CompletableDeferred<PlaybackSubtitleTrack>()
        gateway.downloadSubtitleHandler = { _, _ -> deferred.await() }
        gateway.subtitlesHandler = {
            if (gateway.subtitlesRequests.size == 1) {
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
        loadTracks()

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
        assertEquals(2, gateway.subtitlesRequests.size)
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
        gateway.downloadSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        loadTracks()
        model.download(sampleCandidate())
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `delete requires confirmation and handles busy error and refresh`() = runTest {
        gateway.subtitlesHandler = {
            if (gateway.subtitlesRequests.size == 1) {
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
        val tracks = loadTracks()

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
        gateway.subtitlesHandler = {
            listOf(samplePlaybackSubtitleTrack(id = "downloaded-1", source = "downloaded"))
        }
        gateway.deleteSubtitleHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val track = loadTracks().single()
        model.requestDelete(track)
        model.confirmDelete()
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `download refresh wins over an older track request`() = runTest {
        val old = CompletableDeferred<List<PlaybackSubtitleTrack>>()
        gateway.subtitlesHandler = { withContext(NonCancellable) { old.await() } }
        model.load("item-1", "Arrival")
        val saved = samplePlaybackSubtitleTrack(id = "new", source = "downloaded")
        gateway.downloadSubtitleHandler = { _, _ -> saved }
        gateway.subtitlesHandler = { listOf(saved) }
        model.download(sampleCandidate())
        val refreshed = model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        assertEquals(SubtitleTracksState.Loaded(listOf(saved.toTrackUi())), refreshed.tracks)
        old.complete(emptyList())
        assertEquals(refreshed, model.uiState.value)
        assertEquals(listOf("item-1", "item-1"), gateway.subtitlesRequests)
    }

    @Test
    fun `late mutation results cannot refresh or expire another account on the same item`() =
        runTest {
            val saved = samplePlaybackSubtitleTrack(id = "saved", source = "downloaded")
            gateway.subtitlesHandler = { listOf(saved) }
            val track = loadTracks().single()
            val response = CompletableDeferred<Unit>()
            gateway.downloadSubtitleHandler = { _, _ ->
                withContext(NonCancellable) { response.await() }
                saved
            }
            gateway.deleteSubtitleHandler = { _, _ ->
                withContext(NonCancellable) { response.await() }
                throw MarinerError.Unauthorized()
            }
            model.download(sampleCandidate())
            model.requestDelete(track)
            model.confirmDelete()
            assertNotNull(model.uiState.value.downloadingCandidateKey)
            assertEquals(track.id, model.uiState.value.deletingTrackId)

            session.sessionState.value = testSession(userId = "user-2", username = "other")
            assertEquals(SubtitleManagementUiState(), model.uiState.value)
            gateway.subtitlesHandler = { emptyList() }
            assertTrue(loadTracks().isEmpty())
            val current = model.uiState.value
            response.complete(Unit)
            assertEquals(current, model.uiState.value)
            assertEquals(2, gateway.subtitlesRequests.size)
            assertEquals(0, session.unauthorizedCalls)
            assertEquals("user-2", session.session.value?.userId)
        }

    @Test
    fun `account switch resets state and cancels in-flight work`() = runTest {
        val deferred = CompletableDeferred<List<PlaybackSubtitleCandidate>>()
        gateway.searchSubtitlesHandler = { withContext(NonCancellable) { deferred.await() } }
        loadTracks()
        model.search()
        assertEquals(SubtitleSearchState.Loading, model.uiState.value.search)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val reset = model.uiState.awaitState { it.itemId.isEmpty() }
        assertEquals(SubtitleTracksState.Loading, reset.tracks)
        deferred.complete(listOf(sampleCandidate()))
        assertEquals(SubtitleSearchState.Idle, model.uiState.value.search)
        assertEquals("", model.uiState.value.title)
    }

    @Test
    fun `stale unauthorized after item switch does not expire new item session`() = runTest {
        gateway.subtitlesHandler =
            { itemId -> listOf(samplePlaybackSubtitleTrack(id = "t-$itemId")) }
        gateway.searchSubtitlesHandler = {
            model.load("item-2", "Two")
            throw MarinerError.Unauthorized()
        }
        model.load("item-1", "One")
        model.uiState.awaitState { it.tracks is SubtitleTracksState.Loaded }
        model.search()
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.session.value)
        assertEquals("item-2", model.uiState.value.itemId)
    }

    @Test
    fun `stale unauthorized after account switch does not expire new account`() = runTest {
        gateway.searchSubtitlesHandler = {
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            throw MarinerError.Unauthorized()
        }
        loadTracks()
        model.search()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("user-2", session.session.value?.userId)
        assertEquals("", model.uiState.value.itemId)
    }

    @Test
    fun `stale unauthorized after preview close does not expire session`() = runTest {
        gateway.previewSubtitleHandler = { _, _ ->
            model.closePreview()
            throw MarinerError.Unauthorized()
        }
        loadTracks()
        model.preview(sampleCandidate())
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.session.value)
        assertEquals(SubtitlePreviewState.Closed, model.uiState.value.preview)
    }

    @Test
    fun `subtitle backend 422 and 429 map to distinct localized messages`() = runTest {
        val disabled = context.getString(R.string.subtitles_errorDisabled)
        val quota = context.getString(R.string.subtitles_errorQuota)
        loadTracks()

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
        gateway.subtitlesHandler = { throw MarinerError.Server(422) }
        model.load("item-1", "Arrival")
        val error = model.uiState.awaitState { it.tracks is SubtitleTracksState.Error }
        assertEquals(
            context.getString(R.string.subtitles_errorDisabled),
            (error.tracks as SubtitleTracksState.Error).message
        )
    }
}

package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PlaybackViewModelTest : PlaybackViewModelFixture() {
    @Test
    fun `commentary keeps paused time and burned captions through retry`() = runTest {
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(
                container = "unsupported",
                audioTracks = listOf(
                    AudioTrackResponse(2, language = "en"),
                    AudioTrackResponse(17, language = "fr", title = "Director", commentary = true)
                )
            ).copy(preferredAudioIndex = 2L, hlsAudioSelection = true)
        }
        gateway.snapshot = PlaybackSyncResponse(
            1,
            "user-1",
            1,
            samplePlaybackState(positionSeconds = 30.0),
            "current",
            true,
            "launch"
        )
        gateway.subtitlesHandler = {
            listOf(
                samplePlaybackSubtitleTrack(
                    id = "pgs-1",
                    format = "hdmv_pgs_subtitle",
                    servable = false,
                    burnable = true
                )
            )
        }
        val player = createPlayer()
        player.loadReady("Arrival")
        player.uiState.awaitState { it.extras.subtitles is PlaybackSubtitlesUi.Loaded }
        player.selectSubtitle("pgs-1")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        val ready = player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        val commentary = ready.nativeOptions.single { it.commentary }
        assertEquals("Director", commentary.label)
        assertEquals(2L, ready.nativeOptions.single { it.selected }.serverAudioIndex)
        engine.positionMs = 4_500
        player.togglePlayPause()
        val start = gateway.startHlsHandler
        gateway.startHlsHandler = { throw MarinerError.Server(422) }
        player.switchAudio(commentary)
        val failed = player.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(34_500L, failed.positionMs)
        assertEquals(
            PlaybackUiPhase.Failed(context.getString(R.string.nativePlayer_audioFailed)),
            failed.phase
        )
        gateway.startHlsHandler = start
        player.retry()
        awaitCondition { engine.prepares.size == 3 }
        assertFalse(engine.prepares.last().playWhenReady)
        engine.emit(PlaybackEngineEvent.Ready)
        val retried = player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertTrue(retried.nativeOptions.single { it.selected }.commentary)
        player.switchAudio(ready.nativeOptions.first())
        player.seekTo(12_000)
        awaitCondition { engine.prepares.size == 4 }
        val requests = gateway.startHlsRequests.drop(2)
        assertEquals(listOf(34.5, 34.5, 12.0), requests.map { it.startSeconds })
        assertTrue(requests.all { it.audioIndex == 17L && it.subtitleTrackId == "pgs-1" })
        assertEquals(listOf(true), gateway.launches)
    }

    @Test
    fun `online player applies current thresholds and respects server completion`() = runTest {
        val source = FakePlaybackPreferencesSource(
            PlaybackPreferences(profile = PlaybackProfile(25, 99))
        )
        val initial = PlaybackSyncResponse(1, "user-1", 0, null, "current", true, "launch")
        gateway.snapshot = initial
        gateway.syncHandler = {
            val position = requireNotNull(gateway.mutations.last().positionSeconds)
            initial.copy(
                outcome = "applied",
                revision = gateway.mutations.size.toLong(),
                state = samplePlaybackState(
                    positionSeconds = position,
                    completed = position == 80.0
                )
            )
        }
        val player = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            ticker = ticker,
            preferencesSource = source
        )
        player.loadReady("Arrival", durationMs = 100_000L)
        player.seekTo(24_000L)
        assertTrue(gateway.mutations.isEmpty())
        player.seekTo(74_000L)
        awaitCondition { gateway.mutations.size == 1 }
        source.emit(PlaybackPreferences(profile = PlaybackProfile(25, 75)))
        engine.positionMs = 75_000L
        ticker.tick()
        awaitCondition { gateway.mutations.size == 2 }
        player.seekTo(80_000L)
        awaitCondition { gateway.mutations.size == 3 }
        player.seekTo(90_000L)
        assertEquals(listOf(74.0, 75.0, 80.0), gateway.mutations.map { it.positionSeconds })
    }

    @Test
    fun `resumed HLS ends and replays from content zero on the completion revision`() = runTest {
        resumedHls(30.0)
        val resume = samplePlaybackState(positionSeconds = 30.0, durationSeconds = 300.0)
        val initial = PlaybackSyncResponse(1, "user-1", 8, resume, "current", true, "launch")
        gateway.snapshot = initial
        gateway.syncHandler = {
            val finish = gateway.mutations.size == 1
            initial.copy(
                outcome = "applied",
                state = resume.copy(
                    positionSeconds = if (finish) 300.0 else 20.0,
                    completed = finish
                ),
                revision = if (finish) 9 else 10,
                launchId = null
            )
        }
        val player = createPlayer()
        player.loadReady("Arrival")
        assertEquals(30_000L, player.uiState.value.positionMs)
        engine.positionMs = 270_000L
        engine.emit(PlaybackEngineEvent.Ended)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
        awaitCondition { gateway.mutations.size == 1 }

        player.replay()
        awaitCondition { engine.prepares.size == 2 }
        assertEquals(listOf(30.0, 0.0), gateway.startHlsRequests.map { it.startSeconds })
        engine.emit(PlaybackEngineEvent.Ready)
        val ready = player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(0L, ready.positionMs)
        player.seekTo(20_000L)
        awaitCondition { gateway.mutations.size == 2 }
        assertEquals(listOf(true), gateway.launches)
        assertEquals(listOf("launch", "launch"), gateway.mutations.map { it.launchId })
        assertEquals(listOf("progress", "replay"), gateway.mutations.map { it.intent })
        assertEquals(listOf(8L, 9L), gateway.mutations.map { it.baseRevision })
        assertEquals(listOf(300.0, 20.0), gateway.mutations.map { it.positionSeconds })
    }

    @Test
    fun `replay while finish response is lost retries the original mutation first`() = runTest {
        val initial = PlaybackSyncResponse(1, "user-1", 0, null, "current", true, "launch")
        gateway.snapshot = initial
        val gate = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            when (gateway.mutations.size) {
                1 -> {
                    gate.await()
                    throw MarinerError.Network(IOException())
                }
                2 -> initial.copy(
                    outcome = "duplicate",
                    state = samplePlaybackState(positionSeconds = 100.0, completed = true),
                    revision = 1,
                    launchId = null
                )
                else -> initial.copy(outcome = "conflict")
            }
        }
        val player = createPlayer()
        player.loadReady("Arrival", 100_000L)
        engine.positionMs = 100_000L
        engine.emit(PlaybackEngineEvent.Ended)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
        awaitCondition { gateway.mutations.size == 1 }
        player.replay()
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        player.seekTo(20_000L)
        gate.complete(Unit)
        awaitCondition { gateway.mutations.size == 3 }
        assertEquals(gateway.mutations[0], gateway.mutations[1])
        assertEquals("replay", gateway.mutations.last().intent)
        assertEquals(1L, gateway.mutations.last().baseRevision)
        assertEquals("launch", gateway.mutations.last().launchId)
        assertEquals(listOf(true), gateway.launches)
    }

    @Test
    fun `one launch spans conflict direct fallback and HLS reanchor`() = runTest {
        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(
                audioTracks = listOf(AudioTrackResponse(2), AudioTrackResponse(7))
            ).copy(preferredAudioIndex = 7L, hlsAudioSelection = true)
        }
        gateway.snapshot = PlaybackSyncResponse(
            1,
            "user-1",
            8,
            samplePlaybackState(positionSeconds = 20.0),
            "current",
            true,
            "launch"
        )
        val player = createPlayer()
        player.loadReady("Arrival")
        assertEquals(20_000L, engine.prepares.single().startPositionMs)
        player.seekTo(40_000L)
        awaitCondition { gateway.mutations.size == 1 }
        engine.emit(PlaybackEngineEvent.Failed())
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        player.seekTo(10_000L)
        awaitCondition { engine.prepares.size == 3 }
        player.close()
        assertEquals(listOf(true), gateway.launches)
        assertEquals(listOf(true, true, true), gateway.readOnlyRequests)
        assertEquals(listOf(7L, 7L), gateway.startHlsRequests.map { it.audioIndex })
        assertEquals("launch", gateway.mutations.single().launchId)
        assertTrue(gateway.updateRequests.isEmpty())
        assertTrue(gateway.playbackStateRequests.isEmpty())
    }

    @Test
    fun `direct plan requests stream and resumes saved position`() = runTest {
        gateway.technicalInfoHandler = { sampleTechnicalInfo(itemId = it) }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 30.0, durationSeconds = 100.0)
        }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Arrival")

        assertEquals(listOf("item-1"), gateway.technicalInfoRequests)
        assertEquals(listOf("item-1"), gateway.playbackStateRequests)
        assertEquals(listOf("item-1"), gateway.directRequests)
        assertTrue(gateway.startHlsRequests.isEmpty())
        val prepare = engine.prepares.single()
        assertEquals(PlaybackMode.Direct, prepare.request.source.mode)
        assertEquals(
            "https://media.example.com/api/v1/items/item-1/stream?start_seconds=30.0",
            prepare.request.source.url
        )
        assertEquals(30.0, gateway.directStartSeconds.single() ?: -1.0, 0.0)
        assertEquals(30_000L, prepare.startPositionMs)
        assertTrue(prepare.playWhenReady)
        val loading = viewModel.uiState.value
        assertEquals("Arrival", loading.title)
        assertEquals(PlaybackMode.Direct, loading.mode)
        assertEquals(PlaybackReason.DirectSupported, loading.reason)
        assertEquals(PlaybackUiPhase.Loading, loading.phase)

        engine.duration = 100_000L
        engine.emit(PlaybackEngineEvent.Ready)
        val ready = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(30_000L, ready.positionMs)
        assertEquals(100_000L, ready.durationMs)
        assertTrue(ready.isPlaying)
        engine.emit(PlaybackEngineEvent.Playing)
        assertTrue(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun `completed saved state restarts from the beginning and missing state starts at zero`() =
        runTest {
            gateway.playbackStateHandler = {
                samplePlaybackState(
                    positionSeconds = 80.0,
                    durationSeconds = 100.0,
                    completed = true
                )
            }
            val viewModel = createPlayer()
            viewModel.prepareFirst("Arrival")
            assertEquals(0L, engine.prepares.single().startPositionMs)

            val secondGateway = FakePlaybackGateway()
            val secondEngine = FakePlaybackEngine()
            secondGateway.technicalInfoHandler = {
                sampleTechnicalInfo(probeState = "pending")
            }
            secondGateway.playbackStateHandler = { null }
            val second = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = secondGateway,
                engine = secondEngine
            )
            second.load("item-2", "Second")
            awaitCondition { secondEngine.prepares.size == 1 }
            assertEquals(0.0, secondGateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)
            assertEquals(
                PlaybackReason.ProbePending,
                second.uiState.value.reason
            )
        }

    @Test
    fun `hls session requests resume hdr client id and tracks absolute position`() = runTest {
        gateway.technicalInfoHandler = { hdrTechnicalInfo(it) }
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 120.5, durationSeconds = 300.0)
        }
        gateway.startHlsHandler = { request ->
            hlsResponse(request, "session-hdr", durationSeconds = 300.0).copy(
                activeTiers = listOf("1080p"),
                deliveredMode = "hdr"
            )
        }
        val viewModel = createPlayer(capabilities = hdrCapabilities)

        viewModel.prepareFirst("HDR Movie")

        val start = gateway.startHlsRequests.single()
        assertEquals("item-1", start.itemId)
        assertEquals(120.5, start.startSeconds ?: 0.0, 0.0)
        assertEquals("client-session-1", start.clientSessionId)
        assertEquals(null, start.subtitleTrackId)
        assertEquals(true, start.hdr)
        assertEquals(listOf("/api/v1/hls/session-hdr/master.m3u8"), gateway.hlsMediaRequests)
        val prepare = engine.prepares.single()
        assertEquals(PlaybackMode.Hls, prepare.request.source.mode)
        assertEquals(
            "https://media.example.com/api/v1/hls/session-hdr/master.m3u8",
            prepare.request.source.url
        )
        assertEquals(0L, prepare.startPositionMs)
        assertEquals(PlaybackMode.Hls, viewModel.uiState.value.mode)
        assertEquals(PlaybackReason.HdrUnsupported, viewModel.uiState.value.reason)
        assertEquals(120_500L, viewModel.uiState.value.positionMs)

        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 10_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 130_500L }
        assertEquals(300_000L, viewModel.uiState.value.durationMs)
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(130.5, gateway.updateRequests.single().second.positionSeconds, 0.001)
    }

    @Test
    fun `hls seek is relative to session start and backward seek reanchors session`() = runTest {
        resumedHls(120.5)
        val viewModel = createPlayer()
        viewModel.loadReady("Adaptive")

        viewModel.seekTo(150_000L)
        awaitCondition { engine.seekCalls.size == 1 }
        assertEquals(listOf(29_500L), engine.seekCalls)
        assertEquals(150_000L, viewModel.uiState.value.positionMs)
        awaitCondition { gateway.updateRequests.isNotEmpty() }
        assertEquals(150.0, gateway.updateRequests.last().second.positionSeconds, 0.0)

        viewModel.seekTo(30_000L)
        awaitCondition { engine.prepares.size == 2 }
        assertSingleDelete("hls-session-1")
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(2, gateway.startHlsRequests.size)
        assertEquals(30.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        assertEquals("client-session-2", gateway.startHlsRequests.last().clientSessionId)
        assertEquals(1, engine.releaseCount)
        assertEquals(30_000L, viewModel.uiState.value.positionMs)
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("hls-session-2", gateway.endHlsRequests.last().sessionId)
    }

    @Test
    fun `sd hls starts at zero without hdr and close ends session once`() = runTest {
        gateway.technicalInfoHandler = { sampleTechnicalInfo(container = "asf") }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Adaptive")
        val start = gateway.startHlsRequests.single()
        assertEquals(0.0, start.startSeconds ?: -1.0, 0.0)
        assertEquals(null, start.hdr)
        val sessionId = "hls-session-1"
        assertEquals(PlaybackReason.ContainerUnsupported, viewModel.uiState.value.reason)

        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 1 }
        val ended = gateway.endHlsRequests.single()
        assertEquals(sessionId, ended.sessionId)
        assertEquals("client-session-1", ended.clientSessionId)
        assertEquals(1, engine.releaseCount)

        viewModel.close()
        engine.emit(PlaybackEngineEvent.Failed())
        assertEquals(1, gateway.endHlsRequests.size)
        assertEquals(1, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `progress sync saves periodic throttles explicit seek pause and close final`() = runTest {
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)

        engine.positionMs = 10_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(10.0, gateway.updateRequests.last().second.positionSeconds, 0.0)

        engine.positionMs = 12_000L
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 12_000L }
        assertEquals(1, gateway.updateRequests.size)

        viewModel.seekTo(12_500L)
        awaitCondition { gateway.updateRequests.size == 2 }
        assertEquals(listOf(12_500L), engine.seekCalls)
        assertEquals(12.5, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertEquals(12_500L, viewModel.uiState.value.positionMs)

        viewModel.togglePlayPause()
        assertEquals(1, engine.pauseCalls)
        awaitCondition { gateway.updateRequests.size == 3 }
        assertEquals(12.5, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertFalse(viewModel.uiState.value.isPlaying)

        viewModel.togglePlayPause()
        assertEquals(1, engine.playCalls)
        assertTrue(viewModel.uiState.value.isPlaying)
        engine.positionMs = 20_000L
        viewModel.close()
        awaitCondition { gateway.updateRequests.size == 4 }
        assertEquals(20.0, gateway.updateRequests.last().second.positionSeconds, 0.0)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `failed progress save leaves policy state retryable`() = runTest {
        var calls = 0
        gateway.updateHandler = { itemId, request ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500)
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)

        val first = CompletableDeferred<Unit>()
        gateway.updateHandler = { itemId, request ->
            calls += 1
            if (calls == 1) {
                first.complete(Unit)
                throw MarinerError.Server(500)
            }
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        awaitCondition { first.isCompleted }
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 2 }
        assertEquals(15.0, gateway.updateRequests.last().second.positionSeconds, 0.0)
        ticker.tick()
        awaitCondition { viewModel.uiState.value.positionMs == 15_000L }
        assertEquals(2, gateway.updateRequests.size)
    }

    @Test
    fun `direct runtime failure falls back once to hls at current position and preserves pause`() =
        runTest {
            gateway.technicalInfoHandler = { hdrTechnicalInfo(durationSeconds = 100.0) }
            gateway.startHlsHandler = { request ->
                hlsResponse(request, "fallback-session").copy(
                    deliveredMode = "hdr"
                )
            }
            val capabilities = blue.mariner.mariner.core.playback.PlaybackCapabilities(
                highBitDepthVideoCodecs = setOf("h264", "hevc"),
                hdrVideoCodecs = setOf("h264", "hevc")
            )
            val viewModel = createPlayer(capabilities = capabilities)
            viewModel.prepareFirst("HDR")
            assertEquals(PlaybackMode.Direct, engine.prepares.single().request.source.mode)
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            viewModel.togglePlayPause()
            engine.positionMs = 25_000L
            engine.emit(PlaybackEngineEvent.Failed())
            awaitCondition { engine.prepares.size == 2 }
            val fallback = engine.prepares.last()
            assertEquals(PlaybackMode.Hls, fallback.request.source.mode)
            assertEquals(0L, fallback.startPositionMs)
            assertFalse(fallback.playWhenReady)
            val start = gateway.startHlsRequests.single()
            assertEquals(25.0, start.startSeconds ?: -1.0, 0.0)
            assertEquals("client-session-1", start.clientSessionId)
            assertEquals(true, start.hdr)
            val state = viewModel.uiState.value
            assertEquals(PlaybackMode.Hls, state.mode)
            assertEquals(PlaybackReason.PlaybackError, state.reason)
            assertTrue(state.isFallback)

            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Failed())
            viewModel.assertFailure(R.string.playback_errorMessage)
            assertEquals(1, gateway.startHlsRequests.size)
            assertEquals(2, engine.releaseCount)
            assertSingleDelete("fallback-session")
            assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        }

    @Test
    fun `hls failure ends session and retry starts fresh with a new client session id`() = runTest {
        pendingProbe()
        gateway.startHlsHandler = { request ->
            hlsResponse(request, "session-${gateway.startHlsRequests.size}")
        }
        val viewModel = createPlayer()

        viewModel.prepareFirst("Adaptive")
        engine.emit(PlaybackEngineEvent.Failed())
        viewModel.assertFailure(R.string.playback_errorMessage)
        assertSingleDelete("session-1")
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.releaseCount)

        gateway.technicalInfoHandler = {
            sampleTechnicalInfo(
                container = "asf",
                audioTracks = listOf(AudioTrackResponse(2), AudioTrackResponse(7))
            ).copy(preferredAudioIndex = 7L, hlsAudioSelection = true)
        }
        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 }
        assertEquals(listOf(null, 7L), gateway.startHlsRequests.map { it.audioIndex })
        val retryStart = gateway.startHlsRequests[1]
        assertEquals("client-session-2", retryStart.clientSessionId)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
        awaitCondition { gateway.endHlsRequests.size == 2 }
        assertEquals("session-2", gateway.endHlsRequests.last().sessionId)
        assertEquals("client-session-2", gateway.endHlsRequests.last().clientSessionId)
        assertEquals(2, engine.releaseCount)
    }

    @Test
    fun `unauthorized api result routes session expiry and releases playback`() = runTest {
        gateway.technicalInfoHandler = { throw MarinerError.Unauthorized() }
        val viewModel = createPlayer()

        viewModel.load("item-1", "Arrival")
        awaitCondition { session.unauthorizedCalls == 1 }

        assertExpired()
        assertTrue(engine.prepares.isEmpty())
        assertEquals(0, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `engine 401 on active hls ends session releases player and routes expiry`() = runTest {
        pendingProbe()
        val viewModel = createPlayer()
        viewModel.loadReady("Adaptive")

        engine.emit(PlaybackEngineEvent.Failed(unauthorized = true))
        awaitCondition { session.unauthorizedCalls == 1 && gateway.endHlsRequests.size == 1 }

        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(1, engine.releaseCount)
        assertExpired()
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `progress save 401 routes session expiry and releases playback`() = runTest {
        gateway.updateHandler = { _, _ -> throw MarinerError.Unauthorized() }
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)

        engine.positionMs = 20_000L
        ticker.tick()
        awaitCondition { session.unauthorizedCalls == 1 }

        assertExpired()
        assertEquals(1, engine.releaseCount)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
    }

    @Test
    fun `background pauses and saves final while staying open`() = runTest {
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)
        engine.positionMs = 42_000L

        viewModel.onBackground()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(42.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
        assertEquals(1, engine.pauseCalls)
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.releaseCount)

        viewModel.onBackground()
        assertEquals(1, gateway.updateRequests.size)
        viewModel.onForeground()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertEquals(0, engine.playCalls)
    }

    @Test
    fun `stale item response after replacement is fenced`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.technicalInfoHandler = { itemId ->
            if (itemId == "item-old") {
                started.complete(Unit)
                release.await()
            }
            sampleTechnicalInfo(itemId = itemId)
        }
        val viewModel = createPlayer()

        viewModel.load("item-old", "Old")
        awaitCondition { started.isCompleted }
        viewModel.prepareFirst("New", itemId = "item-new")
        release.complete(Unit)
        awaitCondition { viewModel.uiState.value.itemId == "item-new" }

        assertEquals(listOf("item-old", "item-new"), gateway.technicalInfoRequests)
        assertEquals(listOf("item-new"), gateway.directRequests)
        assertEquals(1, engine.prepares.size)
        assertEquals("New", viewModel.uiState.value.title)
    }

    @Test
    fun `playback expiry waiting at the store cannot clear a same-account replacement`() = runTest {
        val session = PlaybackExpiryFixture()
        val original = session.currentSignOutFence()
        gateway.technicalInfoHandler = { throw MarinerError.Unauthorized() }
        val model = createPlayer(session = session)

        model.load("item-1", "Arrival")
        assertEquals(original, session.dispatched.await())
        session.owner.relogin()
        model.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
        session.release.complete(Unit)

        assertFalse(session.expired.await())
        assertEquals(0, session.owner.unauthorizedCalls)
        assertEquals("user-1", session.session.value?.userId)
    }

    @Test
    fun `late progress 401 after same-account sign-in leaves new playback alone`() = runTest {
        val session = PlaybackExpiryFixture()
        val reply = CompletableDeferred<Unit>()
        gateway.updateHandler = { _, _ ->
            reply.await()
            throw MarinerError.Unauthorized()
        }
        val model = createPlayer(session = session)
        model.load("item-1", "Arrival")
        model.readyFirstSource(engine)
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { gateway.updateRequests.size == 1 }
        session.owner.relogin()
        awaitCondition { engine.releaseCount == 1 }
        model.load("item-2", "Replacement")
        awaitCondition { engine.prepares.size == 2 }
        reply.complete(Unit)

        assertFalse(session.dispatched.isCompleted)
        assertEquals("item-2", model.uiState.value.itemId)
        assertEquals(1, engine.releaseCount)
    }

    @Test
    fun `stale progress save after account switch does not alter new session state`() = runTest {
        val updateGate = CompletableDeferred<Unit>()
        val updateStarted = CompletableDeferred<Unit>()
        val viewModel = createPlayer()
        viewModel.loadReady("Arrival", durationMs = 100_000L)
        gateway.updateHandler = { itemId, request ->
            updateStarted.complete(Unit)
            updateGate.await()
            samplePlaybackState(
                itemId = itemId,
                positionSeconds = request.positionSeconds,
                durationSeconds = request.durationSeconds
            )
        }
        engine.positionMs = 15_000L
        ticker.tick()
        awaitCondition { updateStarted.isCompleted }

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        awaitCondition { engine.releaseCount == 1 }
        updateGate.complete(Unit)

        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        assertEquals("", viewModel.uiState.value.itemId)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(1, gateway.updateRequests.size)
    }

    @Test
    fun `sign out and account switch release player and hls session`() = runTest {
        pendingProbe()
        val viewModel = createPlayer()
        viewModel.loadReady("Adaptive")

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        awaitCondition { engine.releaseCount == 1 && gateway.endHlsRequests.size == 1 }

        assertEquals("hls-session-1", gateway.endHlsRequests.single().sessionId)
        assertEquals("client-session-1", gateway.endHlsRequests.single().clientSessionId)
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)

        val signOutGateway = FakePlaybackGateway()
        val signOutEngine = FakePlaybackEngine()
        val signOutSession = FakeSessionGateway()
        val signOutViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = signOutGateway,
            session = signOutSession,
            engine = signOutEngine
        )
        signOutViewModel.load("item-2", "Arrival")
        awaitCondition { signOutEngine.prepares.size == 1 }
        signOutSession.sessionState.value = null
        awaitCondition { signOutEngine.releaseCount == 1 }
        assertEquals(PlaybackUiPhase.Idle, signOutViewModel.uiState.value.phase)
    }

    @Test
    fun `api network failure maps localized playback error and retry reloads`() = runTest {
        var calls = 0
        gateway.technicalInfoHandler = { itemId ->
            calls += 1
            if (calls == 1) throw MarinerError.Network(IOException("offline"))
            sampleTechnicalInfo(itemId = itemId)
        }
        val viewModel = createPlayer()

        viewModel.load("item-1", "Arrival")
        viewModel.assertFailure(R.string.errors_offline)
        assertEquals(0, engine.prepares.size)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(2, gateway.technicalInfoRequests.size)
    }

    @Test
    fun `network failure on hls start maps localized message`() = runTest {
        pendingProbe()
        gateway.startHlsHandler = { throw MarinerError.Server(500, "raw server prose") }
        val viewModel = createPlayer()

        viewModel.load("item-1", "Adaptive")
        val message = viewModel.assertFailure(R.string.errors_requestFailed)
        assertFalse(message.contains("raw server prose"))
        assertEquals(0, engine.prepares.size)
    }
}

package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.LocalPlaybackAccess
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackLocalPlaybackTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `verified local copy plays direct file without technical info or hls requests`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            gateway.technicalInfoHandler = { error("Technical info must not be requested offline") }
            val engine = FakePlaybackEngine()
            val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)

            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }

            val prepare = engine.prepares.single()
            assertEquals(PlaybackMode.Direct, prepare.request.source.mode)
            assertTrue(prepare.request.source.url.startsWith("file:"))
            assertTrue(prepare.request.source.url.contains(file.name))
            assertNull(prepare.request.httpClient)
            assertTrue(prepare.request.toString().contains("headerCount=0"))
            assertEquals(45_000L, prepare.startPositionMs)
            assertTrue(prepare.playWhenReady)
            assertTrue(gateway.technicalInfoRequests.isEmpty())
            assertTrue(gateway.startHlsRequests.isEmpty())
            assertTrue(gateway.directRequests.isEmpty())
            assertEquals(listOf("item-1"), gateway.localCopyRequests)
            val state = viewModel.uiState.value
            assertTrue(state.isLocal)
            assertEquals(PlaybackMode.Direct, state.mode)

            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            val ready = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            assertTrue(ready.isLocal)
            assertEquals(45_000L, ready.positionMs)
            viewModel.close()
            awaitCondition { engine.releaseCount == 1 }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `offline playback tolerates unavailable saved state and progress save failures`() =
        runTest {
            val file = Files.createTempFile("offline-copy", ".mp4").toFile()
            try {
                file.writeBytes(byteArrayOf(1, 2))
                val gateway = FakePlaybackGateway()
                gateway.localCopyHandler = { itemId ->
                    sampleLocalCopy(file = file, itemId = itemId)
                }
                gateway.playbackStateHandler = {
                    throw MarinerError.Network(IOException("offline"))
                }
                val engine = FakePlaybackEngine()
                val ticker = FakePlaybackTicker()
                val viewModel = createPlaybackViewModel(
                    context = context,
                    gateway = gateway,
                    engine = engine,
                    ticker = ticker
                )

                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                assertEquals(0L, engine.prepares.single().startPositionMs)
                assertTrue(viewModel.uiState.value.isLocal)

                gateway.updateHandler = { _, _ ->
                    throw MarinerError.Network(IOException("offline"))
                }
                engine.duration = 100_000L
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.positionMs = 20_000L
                ticker.tick()
                awaitCondition { gateway.updateRequests.size == 1 }
                engine.positionMs = 30_000L
                viewModel.seekTo(30_000L)
                awaitCondition { gateway.updateRequests.size == 2 }
                viewModel.togglePlayPause()
                awaitCondition { gateway.updateRequests.size == 3 }

                val state = viewModel.uiState.value
                assertEquals(PlaybackUiPhase.Ready, state.phase)
                assertTrue(state.isLocal)
                assertEquals(30_000L, state.positionMs)
                assertEquals(0, engine.releaseCount)

                viewModel.close()
                awaitCondition { gateway.updateRequests.size == 4 }
                awaitCondition { engine.releaseCount == 1 }
                assertEquals(1, engine.releaseCount)
            } finally {
                file.delete()
            }
        }

    @Test
    fun `missing expired or deleted local copy falls back to the online path`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            val expiredGateway = FakePlaybackGateway()
            expiredGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(
                    file = file,
                    itemId = itemId,
                    expiresAt = System.currentTimeMillis() - 1_000L
                )
            }
            val expiredEngine = FakePlaybackEngine()
            val expired = createPlaybackViewModel(
                context = context,
                gateway = expiredGateway,
                engine = expiredEngine
            )
            expired.load("item-1", "Expired")
            awaitCondition { expiredEngine.prepares.size == 1 }
            assertEquals(listOf("item-1"), expiredGateway.technicalInfoRequests)
            assertFalse(expired.uiState.value.isLocal)
            assertEquals(PlaybackMode.Direct, expiredEngine.prepares.single().request.source.mode)
            assertTrue(expiredEngine.prepares.single().request.source.url.startsWith("https://"))

            val deletedGateway = FakePlaybackGateway()
            val deletedFile = File(file.parentFile, "missing-${file.name}")
            deletedGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = deletedFile, itemId = itemId)
            }
            val deletedEngine = FakePlaybackEngine()
            val deleted = createPlaybackViewModel(
                context = context,
                gateway = deletedGateway,
                engine = deletedEngine
            )
            deleted.load("item-2", "Deleted")
            awaitCondition { deletedEngine.prepares.size == 1 }
            assertEquals(listOf("item-2"), deletedGateway.technicalInfoRequests)
            assertFalse(deleted.uiState.value.isLocal)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `missing local copy lookup uses online path when gateway returns null`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(context, gateway = gateway, engine = engine)

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.isNotEmpty() }

        assertFalse(viewModel.uiState.value.isLocal)
        assertEquals(listOf("item-1"), gateway.localCopyRequests)
        assertEquals(listOf("item-1"), gateway.technicalInfoRequests)
    }

    @Test
    fun `sign out account switch and purge release local playback`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val session = FakeSessionGateway()
            val engine = FakePlaybackEngine()
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            val viewModel = createPlaybackViewModel(
                context = context,
                gateway = gateway,
                session = session,
                engine = engine
            )
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready && it.isLocal }

            session.sessionState.value = null
            awaitCondition { engine.releaseCount == 1 }
            assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
            assertFalse(viewModel.uiState.value.isLocal)

            val purgeEngine = FakePlaybackEngine()
            val purgeGateway = FakePlaybackGateway()
            purgeGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            val playbackAccess = LocalPlaybackAccess()
            val purgeViewModel = createPlaybackViewModel(
                context = context,
                gateway = purgeGateway,
                engine = purgeEngine,
                localPlaybackAccess = playbackAccess
            )
            purgeViewModel.load("item-1", "Arrival")
            awaitCondition { purgeEngine.prepares.size == 1 }
            purgeEngine.emit(PlaybackEngineEvent.Ready)
            purgeViewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            playbackAccess.releaseLocalPlayback()
            awaitCondition { purgeEngine.releaseCount == 1 }
            val failed = purgeViewModel.uiState.awaitState {
                it.phase is PlaybackUiPhase.Failed
            }
            assertEquals(
                context.getString(R.string.playback_localUnavailable),
                (failed.phase as PlaybackUiPhase.Failed).message
            )
            assertFalse(failed.isLocal)
            assertTrue(purgeGateway.technicalInfoRequests.isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `local media source classification accepts only direct file urls`() {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            val request = FakePlaybackGateway().localMediaRequest(
                sampleLocalCopy(file = file)
            )
            assertTrue(PlaybackLocalMedia.isLocalFileRequest(request))
            val direct = FakePlaybackGateway().directMediaRequest("item-1")
            assertFalse(PlaybackLocalMedia.isLocalFileRequest(direct))
            val hls = FakePlaybackGateway().hlsMediaRequest("/api/v1/hls/session-1/master.m3u8")
            assertFalse(PlaybackLocalMedia.isLocalFileRequest(hls))
        } finally {
            file.delete()
        }
    }
}

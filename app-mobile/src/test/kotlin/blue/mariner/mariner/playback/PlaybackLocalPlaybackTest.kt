package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import java.io.File
import java.io.IOException
import java.nio.file.Files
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
class PlaybackLocalPlaybackTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `local copy starts from local resume with zero network calls`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.localResumeHandler = { itemId ->
                OfflineLocalPlaybackState(
                    itemId = itemId,
                    positionSeconds = 45.0,
                    durationSeconds = 100.0,
                    completed = false,
                    updatedAt = 10L
                )
            }
            gateway.playbackStateHandler = { error("Network playback state must not be requested") }
            gateway.technicalInfoHandler = { error("Technical info must not be requested offline") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )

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
            assertTrue(gateway.playbackStateRequests.isEmpty())
            assertTrue(gateway.startHlsRequests.isEmpty())
            assertTrue(gateway.directRequests.isEmpty())
            assertEquals(listOf("item-1"), gateway.localCopyRequests)
            assertEquals(listOf("item-1"), gateway.localResumeRequests)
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
    fun `completed and absent local resume start from zero`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            val completedGateway = FakePlaybackGateway()
            completedGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            completedGateway.localResumeHandler = { itemId ->
                OfflineLocalPlaybackState(itemId, 80.0, 100.0, completed = true, updatedAt = 1L)
            }
            val completedEngine = FakePlaybackEngine()
            val completed = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = completedGateway,
                engine = completedEngine
            )
            completed.load("item-1", "Completed")
            awaitCondition { completedEngine.prepares.size == 1 }
            assertEquals(0L, completedEngine.prepares.single().startPositionMs)

            val absentGateway = FakePlaybackGateway()
            absentGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            val absentEngine = FakePlaybackEngine()
            val absent = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = absentGateway,
                engine = absentEngine
            )
            absent.load("item-2", "Fresh")
            awaitCondition { absentEngine.prepares.size == 1 }
            assertEquals(0L, absentEngine.prepares.single().startPositionMs)
            assertTrue(absentGateway.playbackStateRequests.isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `local progress persists throttled seek and completion without server spam`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.updateHandler = { _, _ ->
                throw MarinerError.Network(IOException("offline"))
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
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

            engine.positionMs = 20_000L
            ticker.tick()
            awaitCondition { gateway.saveLocalResumeRequests.size == 1 }
            assertTrue(gateway.updateRequests.isEmpty())
            withContext(Dispatchers.Default) { delay(30L) }
            assertEquals(20.0, gateway.saveLocalResumeRequests.first().positionSeconds, 0.0)
            assertFalse(gateway.saveLocalResumeRequests.first().completed)

            engine.positionMs = 25_000L
            ticker.tick()
            awaitCondition { gateway.saveLocalResumeRequests.size == 2 }
            assertTrue(gateway.updateRequests.isEmpty())

            viewModel.seekTo(30_000L)
            awaitCondition {
                gateway.saveLocalResumeRequests.any {
                    it.positionSeconds == 30.0 && it.durationSeconds == 100.0
                }
            }
            assertTrue(gateway.updateRequests.isEmpty())

            viewModel.togglePlayPause()
            awaitCondition { gateway.saveLocalResumeRequests.size >= 4 }
            viewModel.togglePlayPause()

            engine.positionMs = 96_000L
            ticker.tick()
            awaitCondition {
                gateway.saveLocalResumeRequests.lastOrNull()?.completed == true
            }
            assertTrue(gateway.updateRequests.isEmpty())

            assertTrue(viewModel.uiState.value.isLocal)
            viewModel.close()
            awaitCondition { engine.releaseCount == 1 }
            withContext(Dispatchers.Default) { delay(30L) }
            assertTrue(gateway.updateRequests.isEmpty())
            assertTrue(gateway.technicalInfoRequests.isEmpty())
            assertTrue(gateway.playbackStateRequests.isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `close with unknown duration retains local position without completing`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            val engine = FakePlaybackEngine()
            val player = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )
            player.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.duration = 0L
            engine.emit(PlaybackEngineEvent.Ready)
            player.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 12_500L
            player.close()
            awaitCondition { gateway.saveLocalResumeRequests.isNotEmpty() }
            val saved = gateway.saveLocalResumeRequests.last()
            assertEquals(12.5, saved.positionSeconds, 0.0)
            assertNull(saved.durationSeconds)
            assertFalse(saved.completed)
            assertTrue(gateway.updateRequests.isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `local progress persists across close and restart without network`() = runTest {
        val file = Files.createTempFile("offline-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            val resumeStore = mutableMapOf<String, OfflineLocalPlaybackState>()
            val firstGateway = FakePlaybackGateway()
            firstGateway.localCopyHandler =
                { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            firstGateway.localResumeHandler = { resumeStore["item-1"] }
            firstGateway.saveLocalResumeHandler = { request ->
                resumeStore[request.itemId] = OfflineLocalPlaybackState(
                    itemId = request.itemId,
                    positionSeconds = request.positionSeconds,
                    durationSeconds = request.durationSeconds,
                    completed = request.completed,
                    updatedAt = 5L
                )
                true
            }
            val engine = FakePlaybackEngine()
            val first = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = firstGateway,
                engine = engine
            )
            first.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            first.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            first.seekTo(30_000L)
            awaitCondition { firstGateway.saveLocalResumeRequests.isNotEmpty() }
            first.close()
            awaitCondition { engine.releaseCount == 1 }

            val secondGateway = FakePlaybackGateway()
            secondGateway.localCopyHandler = { itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            secondGateway.localResumeHandler = { resumeStore["item-1"] }
            val secondEngine = FakePlaybackEngine()
            val second = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = secondGateway,
                engine = secondEngine
            )
            second.load("item-1", "Arrival")
            awaitCondition { secondEngine.prepares.size == 1 }

            assertEquals(30_000L, secondEngine.prepares.single().startPositionMs)
            assertTrue(secondGateway.playbackStateRequests.isEmpty())
            assertTrue(secondGateway.technicalInfoRequests.isEmpty())
            assertTrue(secondGateway.directRequests.isEmpty())
            assertTrue(second.uiState.value.isLocal)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `missing expired or deleted local copy falls back online and reconciles rejection`() =
        runTest {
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
                val expired = mainDispatcherRule.createPlaybackViewModel(
                    context = context,
                    gateway = expiredGateway,
                    engine = expiredEngine
                )
                expired.load("item-1", "Expired")
                awaitCondition { expiredEngine.prepares.size == 1 }
                assertEquals(listOf("item-1"), expiredGateway.technicalInfoRequests)
                assertEquals(1, expiredGateway.reconcileLocalCopiesCalls)
                assertFalse(expired.uiState.value.isLocal)
                assertEquals(
                    PlaybackMode.Direct,
                    expiredEngine.prepares.single().request.source.mode
                )
                assertTrue(
                    expiredEngine.prepares.single().request.source.url.startsWith("https://")
                )

                val deletedGateway = FakePlaybackGateway()
                val deletedFile = File(file.parentFile, "missing-${file.name}")
                deletedGateway.localCopyHandler = { itemId ->
                    sampleLocalCopy(file = deletedFile, itemId = itemId)
                }
                val deletedEngine = FakePlaybackEngine()
                val deleted = mainDispatcherRule.createPlaybackViewModel(
                    context = context,
                    gateway = deletedGateway,
                    engine = deletedEngine
                )
                deleted.load("item-2", "Deleted")
                awaitCondition { deletedEngine.prepares.size == 1 }
                assertEquals(listOf("item-2"), deletedGateway.technicalInfoRequests)
                assertEquals(1, deletedGateway.reconcileLocalCopiesCalls)
                assertFalse(deleted.uiState.value.isLocal)
            } finally {
                file.delete()
            }
        }

    @Test
    fun `missing local copy lookup uses online path when gateway returns null`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )

        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.isNotEmpty() }

        assertFalse(viewModel.uiState.value.isLocal)
        assertEquals(listOf("item-1"), gateway.localCopyRequests)
        assertEquals(listOf("item-1"), gateway.technicalInfoRequests)
        assertEquals(0, gateway.reconcileLocalCopiesCalls)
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
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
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
            val purgeViewModel = mainDispatcherRule.createPlaybackViewModel(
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

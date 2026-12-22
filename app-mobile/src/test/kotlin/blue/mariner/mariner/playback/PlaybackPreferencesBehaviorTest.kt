package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.playback.PlaybackSubtitlePreferenceMode
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
class PlaybackPreferencesBehaviorTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private class ManualCountdownSleeper : PlaybackCountdownSleeper {
        private val lock = Any()
        private val gates = ArrayDeque<CompletableDeferred<Unit>>()
        val sleepRequests = CopyOnWriteArrayList<Long>()

        override suspend fun sleep(millis: Long) {
            sleepRequests += millis
            val gate = CompletableDeferred<Unit>()
            synchronized(lock) { gates.addLast(gate) }
            try {
                gate.await()
            } finally {
                synchronized(lock) { gates.remove(gate) }
            }
        }

        fun tick() {
            val gate = synchronized(lock) { gates.removeFirstOrNull() }
                ?: error("No countdown sleep pending")
            gate.complete(Unit)
        }

        fun pendingCount(): Int = synchronized(lock) { gates.size }
    }

    private class EventRecorder(viewModel: PlaybackViewModel) {
        private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        private val job = scope.launch {
            viewModel.events.collect { events += it }
        }

        fun close() {
            job.cancel()
            scope.cancel()
        }
    }

    private fun autoplayPreferences(wait: Int = 3, autoplay: Boolean = true): PlaybackPreferences =
        PlaybackPreferences(
            autoplayNext = autoplay,
            nextUpWait = wait,
            resumeBehaviour = PlaybackResumeBehaviour.Resume
        )

    @Test
    fun `next up wait zero auto plays immediately once the offer is available`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(autoplayPreferences(wait = 0))
        val sleeper = ManualCountdownSleeper()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source,
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            awaitCondition { recorder.events.isNotEmpty() }
            assertEquals(
                listOf<PlaybackEvent>(PlaybackEvent.PlayNext("item-2", "Next Episode")),
                recorder.events.toList()
            )
            assertTrue(sleeper.sleepRequests.isEmpty())
            viewModel.onForeground()
            withContext(Dispatchers.Default) { delay(30L) }
            assertEquals(1, recorder.events.size)
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `next up wait greater than zero counts down and auto plays at zero`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(autoplayPreferences(wait = 3))
        val sleeper = ManualCountdownSleeper()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source,
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertEquals(3, offered.extras.nextUpRemainingSeconds)
            awaitCondition { sleeper.pendingCount() == 1 }
            sleeper.tick()
            viewModel.uiState.awaitState { it.extras.nextUpRemainingSeconds == 2 }
            sleeper.tick()
            viewModel.uiState.awaitState { it.extras.nextUpRemainingSeconds == 1 }
            sleeper.tick()
            awaitCondition { recorder.events.isNotEmpty() }
            assertEquals(
                listOf<PlaybackEvent>(PlaybackEvent.PlayNext("item-2", "Next Episode")),
                recorder.events.toList()
            )
            assertTrue(sleeper.sleepRequests.all { it == 1_000L })
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `autoplay false shows card without countdown and never auto plays`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(autoplayPreferences(autoplay = false))
        val sleeper = ManualCountdownSleeper()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source,
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertNull(offered.extras.nextUpRemainingSeconds)
            withContext(Dispatchers.Default) { delay(40L) }
            assertTrue(recorder.events.isEmpty())
            assertTrue(sleeper.sleepRequests.isEmpty())
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `countdown cancels on dismiss replay close background item change and account change`() =
        runTest {
            suspend fun offerWithCountdown(): Triple<
                PlaybackViewModel,
                ManualCountdownSleeper,
                EventRecorder
                > {
                val gateway = FakePlaybackGateway()
                gateway.nextUpHandler = {
                    PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
                }
                val engine = FakePlaybackEngine()
                val sleeper = ManualCountdownSleeper()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        autoplayPreferences(wait = 5)
                    ),
                    countdownSleeper = sleeper
                )
                val recorder = EventRecorder(viewModel)
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.emit(PlaybackEngineEvent.Ended)
                viewModel.uiState.awaitState { it.extras.nextUp != null }
                awaitCondition { sleeper.pendingCount() == 1 }
                return Triple(viewModel, sleeper, recorder)
            }

            val dismissed = offerWithCountdown()
            dismissed.first.dismissNextUp()
            assertNull(dismissed.first.uiState.value.extras.nextUp)
            assertNull(dismissed.first.uiState.value.extras.nextUpRemainingSeconds)
            awaitCondition { dismissed.second.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(dismissed.third.events.isEmpty())
            dismissed.third.close()
            dismissed.first.close()

            val replayed = offerWithCountdown()
            replayed.first.replay()
            awaitCondition { replayed.second.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(replayed.third.events.isEmpty())
            replayed.third.close()
            replayed.first.close()

            val closed = offerWithCountdown()
            closed.first.close()
            awaitCondition { closed.second.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(closed.third.events.isEmpty())
            closed.third.close()

            val backgrounded = offerWithCountdown()
            backgrounded.first.onBackground()
            awaitCondition { backgrounded.second.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(backgrounded.third.events.isEmpty())
            backgrounded.third.close()
            backgrounded.first.close()

            val itemChanged = offerWithCountdown()
            itemChanged.first.load("item-3", "Other")
            awaitCondition { itemChanged.second.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(itemChanged.third.events.isEmpty())
            itemChanged.third.close()
            itemChanged.first.close()

            val gateway = FakePlaybackGateway()
            gateway.nextUpHandler = {
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            }
            val session = FakeSessionGateway()
            val engine = FakePlaybackEngine()
            val sleeper = ManualCountdownSleeper()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                session = session,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(autoplayPreferences(wait = 5)),
                countdownSleeper = sleeper
            )
            val recorder = EventRecorder(viewModel)
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            viewModel.uiState.awaitState { it.extras.nextUp != null }
            awaitCondition { sleeper.pendingCount() == 1 }
            session.sessionState.value = null
            awaitCondition { viewModel.uiState.value.phase == PlaybackUiPhase.Idle }
            awaitCondition { sleeper.pendingCount() == 0 }
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(recorder.events.isEmpty())
            recorder.close()
        }

    @Test
    fun `turning autoplay off cancels an active countdown and re-enabling restarts it`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(autoplayPreferences(wait = 4))
        val sleeper = ManualCountdownSleeper()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source,
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            viewModel.uiState.awaitState { it.extras.nextUp != null }
            awaitCondition { sleeper.pendingCount() == 1 }

            source.emit(autoplayPreferences(wait = 4, autoplay = false))
            val disabled = viewModel.uiState.awaitState {
                it.extras.nextUp != null && it.extras.nextUpRemainingSeconds == null
            }
            assertNull(disabled.extras.nextUpRemainingSeconds)
            awaitCondition { sleeper.pendingCount() == 0 }
            assertTrue(recorder.events.isEmpty())

            source.emit(autoplayPreferences(wait = 2, autoplay = true))
            viewModel.uiState.awaitState { it.extras.nextUpRemainingSeconds == 2 }
            awaitCondition { sleeper.pendingCount() == 1 }
            sleeper.tick()
            viewModel.uiState.awaitState { it.extras.nextUpRemainingSeconds == 1 }
            sleeper.tick()
            awaitCondition { recorder.events.isNotEmpty() }
            assertEquals(
                PlaybackEvent.PlayNext("item-2", "Next Episode"),
                recorder.events.single()
            )
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `finish stay shows ended overlay and emits no navigation`() = runTest {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(
                    autoplayNext = false,
                    onFinish = PlaybackOnFinishBehaviour.Stay,
                    resumeBehaviour = PlaybackResumeBehaviour.Resume
                )
            )
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            val ended = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
            assertEquals(PlaybackUiPhase.Ended, ended.phase)
            withContext(Dispatchers.Default) { delay(30L) }
            assertTrue(recorder.events.isEmpty())
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `finish home and details emit once after next up resolves with no offer`() = runTest {
        val cases = listOf(
            PlaybackOnFinishBehaviour.Home to PlaybackEvent.GoHome,
            PlaybackOnFinishBehaviour.Details to PlaybackEvent.OpenDetails("item-1")
        )
        cases.forEach { (behaviour, expected) ->
            val gateway = FakePlaybackGateway()
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        autoplayNext = false,
                        onFinish = behaviour,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
            )
            val recorder = EventRecorder(viewModel)
            try {
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.duration = 100_000L
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.positionMs = 100_000L
                engine.emit(PlaybackEngineEvent.Ended)
                awaitCondition { recorder.events.isNotEmpty() }
                assertEquals(listOf(expected), recorder.events.toList())
                engine.emit(PlaybackEngineEvent.Ended)
                viewModel.onForeground()
                withContext(Dispatchers.Default) { delay(30L) }
                assertEquals(1, recorder.events.size)
                awaitCondition { gateway.updateRequests.size == 1 }
                withContext(Dispatchers.Default) { delay(30L) }
                assertEquals(1, gateway.updateRequests.size)
                viewModel.close()
            } finally {
                recorder.close()
            }
        }
    }

    @Test
    fun `next up card takes precedence over finish navigation and auth failure never navigates`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.nextUpHandler = {
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        autoplayNext = false,
                        onFinish = PlaybackOnFinishBehaviour.Home,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
            )
            val recorder = EventRecorder(viewModel)
            try {
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.emit(PlaybackEngineEvent.Ended)
                viewModel.uiState.awaitState { it.extras.nextUp != null }
                withContext(Dispatchers.Default) { delay(30L) }
                assertTrue(recorder.events.isEmpty())
                viewModel.close()
            } finally {
                recorder.close()
            }

            val authGateway = FakePlaybackGateway()
            authGateway.nextUpHandler = { throw MarinerError.Unauthorized() }
            val session = FakeSessionGateway()
            val authEngine = FakePlaybackEngine()
            val authViewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = authGateway,
                session = session,
                engine = authEngine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        autoplayNext = false,
                        onFinish = PlaybackOnFinishBehaviour.Details,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
            )
            val authRecorder = EventRecorder(authViewModel)
            try {
                authViewModel.load("item-1", "Arrival")
                awaitCondition { authEngine.prepares.size == 1 }
                authEngine.emit(PlaybackEngineEvent.Ready)
                authViewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                authEngine.emit(PlaybackEngineEvent.Ended)
                awaitCondition { session.unauthorizedCalls == 1 }
                withContext(Dispatchers.Default) { delay(30L) }
                assertTrue(authRecorder.events.isEmpty())
                assertEquals(PlaybackUiPhase.Idle, authViewModel.uiState.value.phase)
                authViewModel.close()
            } finally {
                authRecorder.close()
            }
        }

    @Test
    fun `local playback applies finish navigation after ended without network`() = runTest {
        val file = Files.createTempFile("finish-local", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.playbackStateHandler = { error("network playback state requested") }
            gateway.technicalInfoHandler = { error("network technical info requested") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        autoplayNext = false,
                        onFinish = PlaybackOnFinishBehaviour.Home,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
            )
            val recorder = EventRecorder(viewModel)
            try {
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.emit(PlaybackEngineEvent.Ended)
                awaitCondition { recorder.events.isNotEmpty() }
                assertEquals(listOf<PlaybackEvent>(PlaybackEvent.GoHome), recorder.events.toList())
                assertTrue(gateway.nextUpRequests.isEmpty())
                assertTrue(gateway.technicalInfoRequests.isEmpty())
                assertTrue(gateway.playbackStateRequests.isEmpty())
                viewModel.close()
            } finally {
                recorder.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `resume ask pauses with prompt and starts at chosen position without writing progress`() =
        runTest {
            val gateway = FakePlaybackGateway()
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            viewModel.load("item-1", "Arrival")
            val prompt = viewModel.uiState.awaitState { it.resumePrompt != null }
            assertEquals(PlaybackResumePromptUi(45_000L, 100_000L), prompt.resumePrompt)
            assertEquals(45_000L, prompt.resumePrompt?.positionMs)
            assertTrue(engine.prepares.isEmpty())
            withContext(Dispatchers.Default) { delay(20L) }
            assertTrue(gateway.updateRequests.isEmpty())

            viewModel.resumeFromPrompt()
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(45_000L, engine.prepares.single().startPositionMs)
            assertNull(viewModel.uiState.value.resumePrompt)
            viewModel.close()
        }

    @Test
    fun `resume prompt restart starts over and preserves saved progress until writes`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
            )
        )
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.resumePrompt != null }
        viewModel.restartFromPrompt()
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(0L, engine.prepares.single().startPositionMs)
        withContext(Dispatchers.Default) { delay(20L) }
        assertTrue(gateway.updateRequests.isEmpty())
        viewModel.close()
    }

    @Test
    fun `resume resume restart and threshold decisions skip the prompt where documented`() =
        runTest {
            val resumeGateway = FakePlaybackGateway()
            resumeGateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            val resumeEngine = FakePlaybackEngine()
            val resumePrefs = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = resumeGateway,
                engine = resumeEngine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
                )
            )
            resumePrefs.load("item-1", "Arrival")
            awaitCondition { resumeEngine.prepares.size == 1 }
            assertEquals(45_000L, resumeEngine.prepares.single().startPositionMs)
            assertNull(resumePrefs.uiState.value.resumePrompt)

            val restartGateway = FakePlaybackGateway()
            restartGateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            val restartEngine = FakePlaybackEngine()
            val restartPrefs = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = restartGateway,
                engine = restartEngine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Restart)
                )
            )
            restartPrefs.load("item-1", "Arrival")
            awaitCondition { restartEngine.prepares.size == 1 }
            assertEquals(0L, restartEngine.prepares.single().startPositionMs)
            assertNull(restartPrefs.uiState.value.resumePrompt)

            val shortGateway = FakePlaybackGateway()
            shortGateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 30.0, durationSeconds = 100.0)
            }
            val shortEngine = FakePlaybackEngine()
            val shortPrefs = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = shortGateway,
                engine = shortEngine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            shortPrefs.load("item-1", "Arrival")
            awaitCondition { shortEngine.prepares.size == 1 }
            assertEquals(30_000L, shortEngine.prepares.single().startPositionMs)
            assertNull(shortPrefs.uiState.value.resumePrompt)

            val nearEndGateway = FakePlaybackGateway()
            nearEndGateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 85.0, durationSeconds = 100.0)
            }
            val nearEndEngine = FakePlaybackEngine()
            val nearEndPrefs = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = nearEndGateway,
                engine = nearEndEngine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            nearEndPrefs.load("item-1", "Arrival")
            awaitCondition { nearEndEngine.prepares.size == 1 }
            assertEquals(85_000L, nearEndEngine.prepares.single().startPositionMs)
            assertNull(nearEndPrefs.uiState.value.resumePrompt)
        }

    @Test
    fun `local offline resume follows the ask preference with zero network`() = runTest {
        val file = Files.createTempFile("resume-local", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.localResumeHandler = { itemId ->
                OfflineLocalPlaybackState(
                    itemId = itemId,
                    positionSeconds = 45.0,
                    durationSeconds = 100.0,
                    completed = false,
                    updatedAt = 1L
                )
            }
            gateway.technicalInfoHandler = { error("network technical info requested") }
            gateway.playbackStateHandler = { error("network playback state requested") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            viewModel.load("item-1", "Arrival")
            val prompt = viewModel.uiState.awaitState { it.resumePrompt != null }
            assertTrue(prompt.isLocal)
            assertEquals(45_000L, prompt.resumePrompt?.positionMs)
            assertTrue(engine.prepares.isEmpty())
            assertTrue(gateway.saveLocalResumeRequests.isEmpty())

            viewModel.restartFromPrompt()
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(0L, engine.prepares.single().startPositionMs)
            assertTrue(gateway.technicalInfoRequests.isEmpty())
            assertTrue(gateway.playbackStateRequests.isEmpty())
            assertTrue(gateway.saveLocalResumeRequests.isEmpty())
            viewModel.close()
        } finally {
            file.delete()
        }
    }

    @Test
    fun `prompt is cleared by cancel close background and auth reset`() = runTest {
        suspend fun promptViewModel(
            session: FakeSessionGateway = FakeSessionGateway()
        ): Pair<PlaybackViewModel, FakePlaybackEngine> {
            val gateway = FakePlaybackGateway()
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                session = session,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            viewModel.load("item-1", "Arrival")
            viewModel.uiState.awaitState { it.resumePrompt != null }
            return viewModel to engine
        }

        val cancelled = promptViewModel()
        cancelled.first.cancelResumePrompt()
        assertNull(cancelled.first.uiState.value.resumePrompt)
        assertEquals(PlaybackUiPhase.Idle, cancelled.first.uiState.value.phase)
        assertTrue(cancelled.second.prepares.isEmpty())

        val closed = promptViewModel()
        closed.first.close()
        assertNull(closed.first.uiState.value.resumePrompt)

        val backgrounded = promptViewModel()
        backgrounded.first.onBackground()
        val paused = backgrounded.first.uiState.value
        assertEquals(PlaybackResumePromptUi(45_000L, 100_000L), paused.resumePrompt)
        assertTrue(backgrounded.second.prepares.isEmpty())
        withContext(Dispatchers.Default) { delay(20L) }
        assertTrue(backgrounded.second.prepares.isEmpty())
        backgrounded.first.onForeground()
        assertEquals(
            PlaybackResumePromptUi(45_000L, 100_000L),
            backgrounded.first.uiState.value.resumePrompt
        )
        backgrounded.first.resumeFromPrompt()
        awaitCondition { backgrounded.second.prepares.size == 1 }
        assertEquals(45_000L, backgrounded.second.prepares.single().startPositionMs)

        val session = FakeSessionGateway()
        val auth = promptViewModel(session)
        session.sessionState.value = null
        auth.first.uiState.awaitState { it.resumePrompt == null }
        assertTrue(auth.second.prepares.isEmpty())
    }

    @Test
    fun `retry after failed prepare preserves the chosen start position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
        }
        val engine = FakePlaybackEngine()
        engine.prepareFailure = RuntimeException("decoder failure")
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
            )
        )
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.resumePrompt != null }
        viewModel.restartFromPrompt()
        val failed = viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertTrue(failed.phase is PlaybackUiPhase.Failed)
        assertEquals(1, engine.prepares.size)
        assertEquals(0L, engine.prepares.single().startPositionMs)

        engine.prepareFailure = null
        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 }
        assertEquals(0L, engine.prepares.last().startPositionMs)
        assertNull(viewModel.uiState.value.resumePrompt)
        viewModel.close()
    }

    @Test
    fun `default volume applies on prepare replay and fallback and clamps out of range`() =
        runTest {
            val cases = listOf(0 to 0f, 70 to 0.7f, 100 to 1f, 150 to 1f, -20 to 0f)
            cases.forEach { (percent, expectedVolume) ->
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(probeState = "pending")
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            defaultVolume = percent,
                            resumeBehaviour = PlaybackResumeBehaviour.Resume,
                            autoplayNext = false
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                assertEquals(expectedVolume, engine.volumes.last(), 0.0001f)
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                viewModel.replay()
                awaitCondition { engine.prepares.size == 2 }
                assertEquals(expectedVolume, engine.volumes.last(), 0.0001f)
                viewModel.close()
            }
        }

    @Test
    fun `subtitle defaults drive automatic selection and re-evaluate only for auto choice`() =
        runTest {
            val originalLocale = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(
                        audioTracks = listOf(
                            AudioTrackResponse(trackIndex = 1, codec = "aac", language = "eng")
                        )
                    )
                }
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr",
                            language = "fr",
                            title = "French"
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr-forced",
                            language = "fr",
                            title = "French forced",
                            forced = true
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val source = FakePlaybackPreferencesSource(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = true,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = source
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val french = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitleOverlayText == "Track fr-forced"
                }
                assertEquals("fr-forced", french.extras.selectedSubtitleId)

                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                viewModel.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track fr"
                }

                viewModel.selectSubtitle("en")
                viewModel.uiState.awaitState { it.extras.selectedSubtitleId == "en" }
                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Off,
                        preferredSubtitleLanguage = "",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                withContext(Dispatchers.Default) { delay(30L) }
                assertEquals("en", viewModel.uiState.value.extras.selectedSubtitleId)
                viewModel.selectSubtitle(null)
                viewModel.uiState.awaitState { it.extras.selectedSubtitleId == null }
                source.emit(
                    PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                        preferredSubtitleLanguage = "fr",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                withContext(Dispatchers.Default) { delay(30L) }
                assertNull(viewModel.uiState.value.extras.selectedSubtitleId)
                viewModel.close()
            } finally {
                Locale.setDefault(originalLocale)
            }
        }

    @Test
    fun `subtitle foreign audio and off modes use verified audio language and forced fallback`() =
        runTest {
            val originalLocale = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                fun createViewModel(
                    audioLanguage: String,
                    preferences: PlaybackPreferences
                ): Pair<PlaybackViewModel, FakePlaybackEngine> {
                    val gateway = FakePlaybackGateway()
                    gateway.technicalInfoHandler = {
                        sampleTechnicalInfo(
                            audioTracks = listOf(
                                AudioTrackResponse(1, "aac", audioLanguage, 2)
                            )
                        )
                    }
                    gateway.subtitlesHandler = {
                        listOf(
                            samplePlaybackSubtitleTrack(
                                id = "en",
                                language = "en",
                                title = "English",
                                isDefault = true
                            ),
                            samplePlaybackSubtitleTrack(
                                id = "fr",
                                language = "fr",
                                title = "French"
                            ),
                            samplePlaybackSubtitleTrack(
                                id = "forced",
                                language = "fr",
                                title = "Forced",
                                forced = true
                            )
                        )
                    }
                    gateway.subtitleVttFetchHandler = { call ->
                        SubtitleVttFetchResult.Success(
                            "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                        )
                    }
                    val engine = FakePlaybackEngine()
                    val viewModel = mainDispatcherRule.createPlaybackViewModel(
                        context,
                        gateway = gateway,
                        engine = engine,
                        preferencesSource = FakePlaybackPreferencesSource(preferences)
                    )
                    viewModel.load("item-1", "Arrival")
                    return viewModel to engine
                }

                val foreign = createViewModel(
                    audioLanguage = "fre",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                        preferredSubtitleLanguage = "en",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { foreign.second.prepares.size == 1 }
                foreign.second.emit(PlaybackEngineEvent.Ready)
                foreign.first.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track en"
                }
                assertEquals("en", foreign.first.uiState.value.extras.selectedSubtitleId)
                foreign.first.close()

                val sameAudio = createViewModel(
                    audioLanguage = "eng",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                        preferredSubtitleLanguage = "eng",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { sameAudio.second.prepares.size == 1 }
                sameAudio.second.emit(PlaybackEngineEvent.Ready)
                sameAudio.first.uiState.awaitState {
                    it.extras.subtitleOverlayText == "Track en"
                }
                assertEquals("en", sameAudio.first.uiState.value.extras.selectedSubtitleId)
                sameAudio.first.close()

                val off = createViewModel(
                    audioLanguage = "eng",
                    preferences = PlaybackPreferences(
                        subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Off,
                        preferredSubtitleLanguage = "en",
                        preferForced = false,
                        resumeBehaviour = PlaybackResumeBehaviour.Resume
                    )
                )
                awaitCondition { off.second.prepares.size == 1 }
                off.second.emit(PlaybackEngineEvent.Ready)
                off.first.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                assertTrue(off.first.uiState.value.extras.offSubtitleSelected)
                assertEquals("forced", off.first.uiState.value.extras.effectiveSubtitleId)
                assertEquals("Forced", off.first.uiState.value.extras.forcedSubtitleLabel)
                off.first.close()
            } finally {
                Locale.setDefault(originalLocale)
            }
        }

    @Test
    fun `production subtitle auto selection ignores device locale and uses container default`() =
        runTest {
            val original = Locale.getDefault()
            Locale.setDefault(Locale.FRANCE)
            try {
                val gateway = FakePlaybackGateway()
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "fr",
                            language = "fr",
                            title = "French"
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 -> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            subtitleDefaultMode = PlaybackSubtitlePreferenceMode.Always,
                            preferredSubtitleLanguage = "",
                            resumeBehaviour = PlaybackResumeBehaviour.Resume
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val state = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                assertEquals("en", state.extras.selectedSubtitleId)
                viewModel.close()
            } finally {
                Locale.setDefault(original)
            }
        }

    @Test
    fun `background during next up fetch suppresses wait zero autoplay until foreground`() =
        runTest {
            val gateway = FakePlaybackGateway()
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<PlaybackNextUpResult>()
            var calls = 0
            gateway.nextUpHandler = {
                calls += 1
                if (calls == 1) {
                    started.complete(Unit)
                    release.await()
                } else {
                    PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
                }
            }
            val engine = FakePlaybackEngine()
            val sleeper = ManualCountdownSleeper()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(autoplayPreferences(wait = 0)),
                countdownSleeper = sleeper
            )
            val recorder = EventRecorder(viewModel)
            try {
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                engine.emit(PlaybackEngineEvent.Ended)
                awaitCondition { started.isCompleted }
                viewModel.onBackground()
                release.complete(
                    PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
                )
                withContext(Dispatchers.Default) { delay(30L) }
                assertTrue(recorder.events.isEmpty())
                assertEquals(1, engine.prepares.size)
                assertNull(viewModel.uiState.value.extras.nextUp)

                viewModel.onForeground()
                awaitCondition { recorder.events.isNotEmpty() }
                assertEquals(
                    listOf<PlaybackEvent>(PlaybackEvent.PlayNext("item-2", "Next Episode")),
                    recorder.events.toList()
                )
                assertEquals(1, engine.prepares.size)
                assertTrue(sleeper.sleepRequests.isEmpty())
                viewModel.close()
            } finally {
                recorder.close()
            }
        }

    @Test
    fun `background during next up fetch suppresses finish navigation until foreground`() =
        runTest {
            val cases = listOf(
                PlaybackOnFinishBehaviour.Home to PlaybackEvent.GoHome,
                PlaybackOnFinishBehaviour.Details to PlaybackEvent.OpenDetails("item-1")
            )
            cases.forEach { (behaviour, expected) ->
                val gateway = FakePlaybackGateway()
                val started = CompletableDeferred<Unit>()
                val release = CompletableDeferred<PlaybackNextUpResult>()
                var calls = 0
                gateway.nextUpHandler = {
                    calls += 1
                    if (calls == 1) {
                        started.complete(Unit)
                        release.await()
                    }
                    PlaybackNextUpResult.None
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            autoplayNext = false,
                            onFinish = behaviour,
                            resumeBehaviour = PlaybackResumeBehaviour.Resume
                        )
                    )
                )
                val recorder = EventRecorder(viewModel)
                try {
                    viewModel.load("item-1", "Arrival")
                    awaitCondition { engine.prepares.size == 1 }
                    engine.emit(PlaybackEngineEvent.Ready)
                    viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
                    engine.emit(PlaybackEngineEvent.Ended)
                    awaitCondition { started.isCompleted }
                    viewModel.onBackground()
                    release.complete(PlaybackNextUpResult.None)
                    withContext(Dispatchers.Default) { delay(30L) }
                    assertTrue(recorder.events.isEmpty())
                    assertEquals(PlaybackUiPhase.Ended, viewModel.uiState.value.phase)

                    viewModel.onForeground()
                    awaitCondition { recorder.events.isNotEmpty() }
                    assertEquals(listOf(expected), recorder.events.toList())
                    viewModel.close()
                } finally {
                    recorder.close()
                }
            }
        }

    @Test
    fun `background during positive wait next up fetch defers offer and countdown`() = runTest {
        val gateway = FakePlaybackGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<PlaybackNextUpResult>()
        var calls = 0
        gateway.nextUpHandler = {
            calls += 1
            if (calls == 1) {
                started.complete(Unit)
                release.await()
            } else {
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            }
        }
        val engine = FakePlaybackEngine()
        val sleeper = ManualCountdownSleeper()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(autoplayPreferences(wait = 3)),
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)
        try {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            awaitCondition { started.isCompleted }
            viewModel.onBackground()
            release.complete(
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            )
            withContext(Dispatchers.Default) { delay(30L) }
            assertTrue(recorder.events.isEmpty())
            assertNull(viewModel.uiState.value.extras.nextUp)
            assertEquals(0, sleeper.pendingCount())

            viewModel.onForeground()
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertEquals(3, offered.extras.nextUpRemainingSeconds)
            awaitCondition { sleeper.pendingCount() == 1 }
            assertTrue(recorder.events.isEmpty())
            viewModel.close()
        } finally {
            recorder.close()
        }
    }

    @Test
    fun `retry after hls runtime failure starts from current absolute position`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
            )
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 45_000L
        engine.emit(PlaybackEngineEvent.Failed())
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(0.0, gateway.startHlsRequests.single().startSeconds ?: -1.0, 0.0)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 2 }
        assertEquals(45.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
    }

    @Test
    fun `retry after reanchor failure starts from the reanchor target`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val defaultStart = gateway.startHlsHandler
        gateway.startHlsHandler = { request ->
            if (gateway.startHlsRequests.size == 2) {
                throw MarinerError.Server(500)
            }
            defaultStart(request)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume)
            )
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.seekableEndMs = 20_000L
        viewModel.seekTo(90_000L)
        viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
        assertEquals(2, gateway.startHlsRequests.size)

        viewModel.retry()
        awaitCondition { engine.prepares.size == 2 && gateway.startHlsRequests.size == 3 }
        assertEquals(90.0, gateway.startHlsRequests.last().startSeconds ?: -1.0, 0.0)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        viewModel.close()
    }

    @Test
    fun `resume preference change while prompt is open resolves the prompt`() = runTest {
        suspend fun promptWith(
            behaviour: PlaybackResumeBehaviour
        ): Triple<PlaybackViewModel, FakePlaybackEngine, FakePlaybackPreferencesSource> {
            val gateway = FakePlaybackGateway()
            gateway.playbackStateHandler = {
                samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
            }
            val engine = FakePlaybackEngine()
            val source = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
            )
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = source
            )
            viewModel.load("item-1", "Arrival")
            viewModel.uiState.awaitState { it.resumePrompt != null }
            source.emit(PlaybackPreferences(resumeBehaviour = behaviour))
            return Triple(viewModel, engine, source)
        }

        val (resumed, resumeEngine, _) = promptWith(PlaybackResumeBehaviour.Resume)
        awaitCondition { resumeEngine.prepares.size == 1 }
        assertEquals(45_000L, resumeEngine.prepares.single().startPositionMs)
        assertNull(resumed.uiState.value.resumePrompt)
        resumed.close()

        val (restarted, restartEngine, _) = promptWith(PlaybackResumeBehaviour.Restart)
        awaitCondition { restartEngine.prepares.size == 1 }
        assertEquals(0L, restartEngine.prepares.single().startPositionMs)
        assertNull(restarted.uiState.value.resumePrompt)
        restarted.close()
    }

    @Test
    fun `default volume changes apply to the active playback engine`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(
            PlaybackPreferences(
                defaultVolume = 70,
                autoplayNext = false,
                resumeBehaviour = PlaybackResumeBehaviour.Resume
            )
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source
        )
        viewModel.load("item-1", "Adaptive")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        assertEquals(0.7f, engine.volumes.last(), 0.0001f)

        source.emit(
            PlaybackPreferences(
                defaultVolume = 35,
                autoplayNext = false,
                resumeBehaviour = PlaybackResumeBehaviour.Resume
            )
        )
        awaitCondition { engine.volumes.last() == 0.35f }
        assertEquals(0.35f, engine.volumes.last(), 0.0001f)
        viewModel.close()
    }

    @Test
    fun `foreign audio canonicalizes en with eng and fr with fra`() = runTest {
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            suspend fun selectedTrack(audioLanguage: String, preferred: String): String? {
                val gateway = FakePlaybackGateway()
                gateway.technicalInfoHandler = {
                    sampleTechnicalInfo(
                        audioTracks = listOf(
                            AudioTrackResponse(1, "aac", audioLanguage, 2)
                        )
                    )
                }
                gateway.subtitlesHandler = {
                    listOf(
                        samplePlaybackSubtitleTrack(
                            id = "fr-default",
                            language = "fr",
                            title = "French",
                            isDefault = true
                        ),
                        samplePlaybackSubtitleTrack(
                            id = "en",
                            language = "en",
                            title = "English"
                        )
                    )
                }
                gateway.subtitleVttFetchHandler = { call ->
                    SubtitleVttFetchResult.Success(
                        "WEBVTT\n\n00:00:00.000 --> 00:01:00.000\nTrack ${call.trackId}\n"
                    )
                }
                val engine = FakePlaybackEngine()
                val viewModel = mainDispatcherRule.createPlaybackViewModel(
                    context,
                    gateway = gateway,
                    engine = engine,
                    preferencesSource = FakePlaybackPreferencesSource(
                        PlaybackPreferences(
                            subtitleDefaultMode = PlaybackSubtitlePreferenceMode.ForeignAudio,
                            preferredSubtitleLanguage = preferred,
                            resumeBehaviour = PlaybackResumeBehaviour.Resume
                        )
                    )
                )
                viewModel.load("item-1", "Arrival")
                awaitCondition { engine.prepares.size == 1 }
                engine.emit(PlaybackEngineEvent.Ready)
                val state = viewModel.uiState.awaitState {
                    it.phase == PlaybackUiPhase.Ready &&
                        it.extras.subtitles is PlaybackSubtitlesUi.Loaded
                }
                val selected = state.extras.selectedSubtitleId
                viewModel.close()
                return selected
            }

            assertEquals("fr-default", selectedTrack("eng", "en"))
            assertEquals("fr-default", selectedTrack("fra", "fr"))
            assertEquals("en", selectedTrack("fra", "en"))
            assertEquals("fr-default", selectedTrack("eng", "fr"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `cancelled resume prompt returns to loadable idle state`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
            )
        )
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.resumePrompt != null }
        viewModel.cancelResumePrompt()
        assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
        assertEquals("", viewModel.uiState.value.itemId)
        assertTrue(engine.prepares.isEmpty())

        viewModel.load("item-1", "Arrival")
        val prompt = viewModel.uiState.awaitState { it.resumePrompt != null }
        assertEquals(45_000L, prompt.resumePrompt?.positionMs)
        assertTrue(engine.prepares.isEmpty())
        viewModel.resumeFromPrompt()
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(45_000L, engine.prepares.single().startPositionMs)
        viewModel.close()
    }

    @Test
    fun `resume preference change while prompt is backgrounded resolves on foreground`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.playbackStateHandler = {
            samplePlaybackState(positionSeconds = 45.0, durationSeconds = 100.0)
        }
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(
            PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
        )
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = source
        )
        viewModel.load("item-1", "Arrival")
        viewModel.uiState.awaitState { it.resumePrompt != null }
        viewModel.onBackground()
        source.emit(PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume))
        withContext(Dispatchers.Default) { delay(30L) }
        assertTrue(engine.prepares.isEmpty())
        assertTrue(viewModel.uiState.value.resumePrompt != null)

        viewModel.onForeground()
        awaitCondition { engine.prepares.size == 1 }
        assertEquals(45_000L, engine.prepares.single().startPositionMs)
        assertNull(viewModel.uiState.value.resumePrompt)
        viewModel.close()
    }
}

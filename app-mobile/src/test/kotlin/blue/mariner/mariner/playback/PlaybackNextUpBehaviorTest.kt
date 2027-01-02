package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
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
class PlaybackNextUpBehaviorTest {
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

    private val nextEpisode = PlaybackNextUpResult.Available(
        PlaybackNextUpItem("item-2", "Next Episode")
    )

    private inner class NextUpScenario(
        preferences: PlaybackPreferences,
        fetch: suspend () -> PlaybackNextUpResult
    ) {
        val session = FakeSessionGateway()
        val source = FakePlaybackPreferencesSource(preferences)
        val sleeper = ManualCountdownSleeper()
        val engine = FakePlaybackEngine()
        val gateway = FakePlaybackGateway().apply { nextUpHandler = { fetch() } }
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            session = session,
            engine = engine,
            preferencesSource = source,
            countdownSleeper = sleeper
        )
        val recorder = EventRecorder(viewModel)

        suspend fun endEpisode() {
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.duration = 100_000L
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.positionMs = 100_000L
            engine.emit(PlaybackEngineEvent.Ended)
        }
    }

    private suspend fun withNextUp(
        preferences: PlaybackPreferences,
        fetch: suspend () -> PlaybackNextUpResult = { nextEpisode },
        check: suspend NextUpScenario.() -> Unit
    ) {
        val scenario = NextUpScenario(preferences, fetch)
        try {
            scenario.endEpisode()
            scenario.check()
        } finally {
            scenario.recorder.close()
            scenario.viewModel.close()
        }
    }

    @Test
    fun `next up wait zero auto plays immediately once the offer is available`() = runTest {
        withNextUp(autoplayPreferences(wait = 0)) {
            awaitCondition { recorder.events.isNotEmpty() }
            assertEquals(
                listOf<PlaybackEvent>(PlaybackEvent.PlayNext("item-2", "Next Episode")),
                recorder.events.toList()
            )
            assertTrue(sleeper.sleepRequests.isEmpty())
            viewModel.onForeground()
            withContext(Dispatchers.Default) { delay(30L) }
            assertEquals(1, recorder.events.size)
        }
    }

    @Test
    fun `next up wait greater than zero counts down and auto plays at zero`() = runTest {
        withNextUp(autoplayPreferences(wait = 3)) {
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
        }
    }

    @Test
    fun `autoplay false shows card without countdown and never auto plays`() = runTest {
        withNextUp(autoplayPreferences(autoplay = false)) {
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertNull(offered.extras.nextUpRemainingSeconds)
            withContext(Dispatchers.Default) { delay(40L) }
            assertTrue(recorder.events.isEmpty())
            assertTrue(sleeper.sleepRequests.isEmpty())
        }
    }

    @Test
    fun `countdown cancels on dismiss replay close background item change and account change`() =
        runTest {
            suspend fun verifyCancellation(action: suspend NextUpScenario.() -> Unit) {
                withNextUp(autoplayPreferences(wait = 5)) {
                    viewModel.uiState.awaitState { it.extras.nextUp != null }
                    awaitCondition { sleeper.pendingCount() == 1 }
                    action()
                    awaitCondition { sleeper.pendingCount() == 0 }
                    assertTrue(recorder.events.isEmpty())
                }
            }

            verifyCancellation {
                viewModel.dismissNextUp()
                assertNull(viewModel.uiState.value.extras.nextUp)
                assertNull(viewModel.uiState.value.extras.nextUpRemainingSeconds)
            }
            verifyCancellation { viewModel.replay() }
            verifyCancellation { viewModel.close() }
            verifyCancellation { viewModel.onBackground() }
            verifyCancellation {
                viewModel.minimize()
                viewModel.onBackground()
                viewModel.onForeground()
                viewModel.showFullscreen("item-1", "Arrival")
                assertNull(viewModel.uiState.value.extras.nextUpRemainingSeconds)
            }
            verifyCancellation { viewModel.load("item-3", "Other") }
            verifyCancellation {
                session.sessionState.value = null
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
            }
        }

    @Test
    fun `late zero wait offer stays manual while browsing and after expansion`() = runTest {
        for (expand in listOf(false, true)) {
            val result = CompletableDeferred<PlaybackNextUpResult>()
            withNextUp(autoplayPreferences(wait = 0), fetch = { result.await() }) {
                viewModel.minimize()
                if (expand) viewModel.showFullscreen("item-1", "Arrival")
                result.complete(nextEpisode)
                val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
                assertNull(offered.extras.nextUpRemainingSeconds)
                assertTrue(recorder.events.isEmpty())
            }
        }
    }

    @Test
    fun `turning autoplay off cancels an active countdown and re-enabling restarts it`() = runTest {
        withNextUp(autoplayPreferences(wait = 4)) {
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
        }
    }

    private val finishCases = listOf(
        PlaybackOnFinishBehaviour.Home to PlaybackEvent.GoHome,
        PlaybackOnFinishBehaviour.Details to PlaybackEvent.OpenDetails("item-1")
    )

    private fun finishPreferences(behaviour: PlaybackOnFinishBehaviour) =
        autoplayPreferences(autoplay = false).copy(onFinish = behaviour)

    @Test
    fun `finish stay shows ended overlay and emits no navigation`() = runTest {
        withNextUp(finishPreferences(PlaybackOnFinishBehaviour.Stay), {
            PlaybackNextUpResult.None
        }) {
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ended }
            withContext(Dispatchers.Default) { delay(30L) }
            assertTrue(recorder.events.isEmpty())
        }
    }

    @Test
    fun `finish home and details emit once after next up resolves with no offer`() = runTest {
        finishCases.forEach { (behaviour, expected) ->
            withNextUp(finishPreferences(behaviour), { PlaybackNextUpResult.None }) {
                awaitCondition { recorder.events.isNotEmpty() }
                assertEquals(listOf(expected), recorder.events.toList())
                engine.emit(PlaybackEngineEvent.Ended)
                viewModel.onForeground()
                awaitCondition { gateway.updateRequests.size == 1 }
                withContext(Dispatchers.Default) { delay(30L) }
                assertEquals(1, recorder.events.size)
                assertEquals(1, gateway.updateRequests.size)
            }
        }
    }

    @Test
    fun `next up card takes precedence over finish navigation and auth failure never navigates`() =
        runTest {
            withNextUp(finishPreferences(PlaybackOnFinishBehaviour.Home)) {
                viewModel.uiState.awaitState { it.extras.nextUp != null }
                assertTrue(recorder.events.isEmpty())
            }
            withNextUp(
                finishPreferences(PlaybackOnFinishBehaviour.Details),
                fetch = { throw MarinerError.Unauthorized() }
            ) {
                awaitCondition { session.unauthorizedCalls == 1 }
                viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Idle }
                assertTrue(recorder.events.isEmpty())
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

    private suspend fun interruptNextUp(
        preferences: PlaybackPreferences,
        result: PlaybackNextUpResult = nextEpisode,
        onReturn: suspend NextUpScenario.() -> Unit
    ) {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        withNextUp(preferences, fetch = {
            if (started.complete(Unit)) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
            result
        }) {
            awaitCondition { started.isCompleted }
            viewModel.onBackground()
            awaitCondition { cancelled.isCompleted }
            assertTrue(recorder.events.isEmpty())
            assertEquals(PlaybackUiPhase.Ended, viewModel.uiState.value.phase)
            assertNull(viewModel.uiState.value.extras.nextUp)
            assertEquals(0, sleeper.pendingCount())
            assertEquals(1, engine.prepares.size)
            viewModel.onForeground()
            onReturn()
            assertEquals(1, engine.prepares.size)
        }
    }

    @Test
    fun `background during next up fetch suppresses wait zero autoplay until foreground`() =
        runTest {
            interruptNextUp(autoplayPreferences(wait = 0)) {
                awaitCondition { recorder.events.isNotEmpty() }
                assertEquals(
                    PlaybackEvent.PlayNext("item-2", "Next Episode"),
                    recorder.events.single()
                )
                assertTrue(sleeper.sleepRequests.isEmpty())
            }
        }

    @Test
    fun `background during next up fetch suppresses finish navigation until foreground`() =
        runTest {
            finishCases.forEach { (behaviour, expected) ->
                interruptNextUp(finishPreferences(behaviour), PlaybackNextUpResult.None) {
                    awaitCondition { recorder.events.isNotEmpty() }
                    assertEquals(listOf(expected), recorder.events.toList())
                }
            }
        }

    @Test
    fun `background during positive wait next up fetch defers offer and countdown`() = runTest {
        interruptNextUp(autoplayPreferences(wait = 3)) {
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertEquals(3, offered.extras.nextUpRemainingSeconds)
            awaitCondition { sleeper.pendingCount() == 1 }
            assertTrue(recorder.events.isEmpty())
        }
    }
}

package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLifecycleCoordinatorTest {
    @Test
    fun `cancelled restore propagates without reporting a maintenance failure`() = runTest {
        val gateway = OfflineFakeSessionGateway(offlineTestSession())
        val cancelled = CancellationException()
        val hooks = RecordingHooks().apply { onRestoreHandler = { throw cancelled } }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())

        val result = runCatching { coordinator.onRestoreCompleted() }

        assertEquals(cancelled, result.exceptionOrNull())
        assertFalse(coordinator.maintenanceNotice.value)
    }

    @Test
    fun `restore completes once with the current session and ignores duplicate emissions`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val gateway = OfflineFakeSessionGateway(session)
            val hooks = RecordingHooks()
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())

            coordinator.onRestoreCompleted()
            coordinator.onSessionChanged(session)

            assertEquals(listOf("restore:user-1"), hooks.events)
            assertEquals(1, hooks.restoreCalls)
            assertFalse(coordinator.maintenanceNotice.value)
        }

    @Test
    fun `restore without a session calls on restore null and foreground retries maintenance`() =
        runTest {
            val gateway = OfflineFakeSessionGateway(null)
            val hooks = RecordingHooks()
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())

            coordinator.onRestoreCompleted()
            coordinator.onForeground()

            assertEquals(listOf("restore:null", "maintenance:null"), hooks.events)
            assertEquals(0, gateway.restoreCalls)
        }

    @Test
    fun `session signs in and account switch releases playback before switching`() = runTest {
        val gateway = OfflineFakeSessionGateway(null)
        val hooks = RecordingHooks()
        val playback = LocalPlaybackAccess()
        val events = CopyOnWriteArrayList<String>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            playback.releaseSignals.collect { events += "release" }
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
        coordinator.onRestoreCompleted()
        hooks.events.clear()

        val first = offlineTestSession(userId = "user-1")
        gateway.sessionState.value = first
        coordinator.onSessionChanged(first)

        assertEquals(listOf("signedIn:user-1"), hooks.events)
        testScheduler.runCurrent()
        assertTrue(events.isEmpty())

        val second = offlineTestSession(userId = "user-2", username = "other")
        gateway.sessionState.value = second
        coordinator.onSessionChanged(second)
        testScheduler.runCurrent()

        assertEquals(listOf("signedIn:user-1", "switched:user-2"), hooks.events)
        assertEquals(listOf("release"), events)
    }

    @Test
    fun `sign out clears credentials first then purges captured account locally`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val gateway = OfflineFakeSessionGateway(session)
        val hooks = RecordingHooks()
        val playback = LocalPlaybackAccess()
        val releases = CopyOnWriteArrayList<String>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            playback.releaseSignals.collect { releases += "release" }
        }
        val order = CopyOnWriteArrayList<String>()
        hooks.onSignOutHandler = { captured ->
            assertNull(gateway.sessionState.value)
            assertEquals("user-1", captured?.userId)
            order += "hook:${captured?.userId}"
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
        coordinator.onRestoreCompleted()
        hooks.events.clear()

        gateway.onSignOut = { order += "gateway" }
        coordinator.signOut()
        testScheduler.runCurrent()

        assertEquals(listOf("hook:user-1", "gateway"), order)
        assertNull(gateway.sessionState.value)
        assertEquals(1, gateway.signOutCalls)
        assertEquals(listOf("release"), releases)
        assertEquals(listOf("signOut:user-1", "restore:null"), hooks.events.toList())
    }

    @Test
    fun `stale sign out waits on coordinator lock and skips clear playback release and purge`() =
        runTest {
            val first = offlineTestSession(userId = "user-1")
            val second = offlineTestSession(userId = "user-2", username = "other")
            val gateway = OfflineFakeSessionGateway(first)
            val hooks = RecordingHooks()
            val playback = LocalPlaybackAccess()
            val releases = CopyOnWriteArrayList<String>()
            backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playback.releaseSignals.collect { releases += "release" }
            }
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
            coordinator.onRestoreCompleted()
            hooks.events.clear()
            val staleFence = checkNotNull(gateway.currentSignOutFence())
            val maintenanceStarted = CompletableDeferred<Unit>()
            val releaseMaintenance = CompletableDeferred<Unit>()
            hooks.onRetryHandler = {
                maintenanceStarted.complete(Unit)
                releaseMaintenance.await()
            }

            val gating = async { coordinator.onForeground() }
            maintenanceStarted.await()
            gateway.sessionState.value = second
            val staleSignOut = async { coordinator.signOut(staleFence) }
            releaseMaintenance.complete(Unit)
            gating.await()
            val accepted = staleSignOut.await()

            assertFalse(accepted)
            assertEquals(0, gateway.signOutCalls)
            assertTrue(
                hooks.events.none {
                    it.startsWith("signOut:") || it == "restore:null"
                }
            )
            assertEquals(second, gateway.sessionState.value)
            testScheduler.runCurrent()
            assertTrue(releases.isEmpty())
            assertFalse(coordinator.maintenanceNotice.value)
        }

    @Test
    fun `gateway suspending then rejecting stale sign out skips release purge and null restore`() =
        runTest {
            val first = offlineTestSession(userId = "user-1")
            val second = offlineTestSession(userId = "user-2", username = "other")
            val gateway = OfflineFakeSessionGateway(first)
            val hooks = RecordingHooks()
            val playback = LocalPlaybackAccess()
            val releases = CopyOnWriteArrayList<String>()
            backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playback.releaseSignals.collect { releases += "release" }
            }
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
            coordinator.onRestoreCompleted()
            hooks.events.clear()
            val staleFence = checkNotNull(gateway.currentSignOutFence())
            val signOutStarted = CompletableDeferred<Unit>()
            val releaseSignOut = CompletableDeferred<Unit>()
            gateway.beforeAcceptSignOut = {
                signOutStarted.complete(Unit)
                releaseSignOut.await()
            }

            val signOutResult = async { coordinator.signOut(staleFence) }
            signOutStarted.await()
            gateway.sessionState.value = second
            releaseSignOut.complete(Unit)
            val accepted = signOutResult.await()

            assertFalse(accepted)
            assertEquals(second, gateway.sessionState.value)
            assertTrue(
                hooks.events.none {
                    it.startsWith("signOut:") || it == "restore:null"
                }
            )
            testScheduler.runCurrent()
            assertTrue(releases.isEmpty())
            assertFalse(coordinator.maintenanceNotice.value)
        }

    @Test
    fun `cancelled pre-acceptance sign out stays retryable without stuck guard`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val gateway = OfflineFakeSessionGateway(session)
        val hooks = RecordingHooks()
        val playback = LocalPlaybackAccess()
        val releases = CopyOnWriteArrayList<String>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            playback.releaseSignals.collect { releases += "release" }
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
        coordinator.onRestoreCompleted()
        hooks.events.clear()
        val fence = checkNotNull(gateway.currentSignOutFence())
        val acceptStarted = CompletableDeferred<Unit>()
        val acceptGate = CompletableDeferred<Unit>()
        gateway.beforeAcceptSignOut = {
            acceptStarted.complete(Unit)
            acceptGate.await()
        }

        val cancelled = async { coordinator.signOut(fence) }
        acceptStarted.await()
        cancelled.cancel()
        cancelled.join()

        assertEquals(session, gateway.sessionState.value)
        assertEquals(0, gateway.signOutCalls)
        assertTrue(
            hooks.events.none {
                it.startsWith("signOut:") || it == "restore:null"
            }
        )
        testScheduler.runCurrent()
        assertTrue(releases.isEmpty())

        gateway.beforeAcceptSignOut = {}
        assertTrue(coordinator.signOut(fence))

        assertNull(gateway.sessionState.value)
        assertEquals(1, gateway.signOutCalls)
        assertEquals(listOf("signOut:user-1", "restore:null"), hooks.events.toList())
        testScheduler.runCurrent()
        assertEquals(listOf("release"), releases)
    }

    @Test
    fun `accepted sign out completes local purge and null restore after caller cancellation`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val gateway = OfflineFakeSessionGateway(session)
            val hooks = RecordingHooks()
            val playback = LocalPlaybackAccess()
            val releases = CopyOnWriteArrayList<String>()
            backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playback.releaseSignals.collect { releases += "release" }
            }
            val hookStarted = CompletableDeferred<Unit>()
            val releaseHook = CompletableDeferred<Unit>()
            hooks.onSignOutHandler = {
                hookStarted.complete(Unit)
                releaseHook.await()
            }
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
            coordinator.onRestoreCompleted()
            hooks.events.clear()

            val signOutJob = launch { coordinator.signOut() }
            hookStarted.await()
            signOutJob.cancel()
            releaseHook.complete(Unit)
            signOutJob.join()

            assertNull(gateway.sessionState.value)
            assertEquals(0, gateway.signOutCalls)
            assertEquals(listOf("signOut:user-1", "restore:null"), hooks.events.toList())
            testScheduler.runCurrent()
            assertEquals(listOf("release"), releases)
        }

    @Test
    fun `hook failure never crashes or leaks exception text and still signs out`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val gateway = OfflineFakeSessionGateway(session)
        val hooks = RecordingHooks()
        hooks.onRestoreHandler = { throw IllegalStateException("session-token secret") }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())

        coordinator.onRestoreCompleted()

        assertTrue(coordinator.maintenanceNotice.value)

        hooks.onSignOutHandler = { throw IllegalStateException("session-token secret") }
        coordinator.signOut()

        assertNull(gateway.sessionState.value)
        assertEquals(1, gateway.signOutCalls)
        assertTrue(coordinator.maintenanceNotice.value)
        coordinator.clearMaintenanceNotice()
        assertFalse(coordinator.maintenanceNotice.value)
    }

    @Test
    fun `failed local clear still releases purges and surfaces storage error after acceptance`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val gateway = OfflineFakeSessionGateway(session)
            gateway.acceptCompletionFailure = SessionStorageException(IOException("storage"))
            val hooks = RecordingHooks()
            val playback = LocalPlaybackAccess()
            val releases = CopyOnWriteArrayList<String>()
            backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playback.releaseSignals.collect { releases += "release" }
            }
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
            coordinator.onRestoreCompleted()
            hooks.events.clear()

            val error = runCatching { coordinator.signOut() }.exceptionOrNull()

            assertTrue(error is SessionStorageException)
            assertNull(gateway.sessionState.value)
            assertEquals(1, gateway.signOutCalls)
            assertEquals(listOf("signOut:user-1", "restore:null"), hooks.events.toList())
            testScheduler.runCurrent()
            assertEquals(listOf("release"), releases)
        }

    @Test
    fun `incomplete local purge and pending foreground cleanup surface maintenance notice`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val gateway = OfflineFakeSessionGateway(session)
            val hooks = RecordingHooks()
            hooks.onSignOutOutcome = OfflinePurgeOutcome(
                complete = false,
                localCleanupPending = true
            )
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
            coordinator.onRestoreCompleted()

            coordinator.signOut()

            assertTrue(coordinator.maintenanceNotice.value)
            hooks.maintenanceSummary = OfflineRetrySummary(pendingPurges = 1, pendingItems = 0)
            coordinator.onForeground()
            assertTrue(coordinator.maintenanceNotice.value)
            hooks.maintenanceSummary = OfflineRetrySummary(0, 0)
            coordinator.onForeground()
            assertFalse(coordinator.maintenanceNotice.value)
        }

    @Test
    fun `slow hook and slow logout do not block credential clear or local purge`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val gateway = OfflineFakeSessionGateway(session)
        val hooks = RecordingHooks()
        val logoutStarted = CompletableDeferred<Unit>()
        val releaseLogout = CompletableDeferred<Unit>()
        gateway.onSignOut = {
            logoutStarted.complete(Unit)
            releaseLogout.await()
        }
        val hookStarted = CompletableDeferred<Unit>()
        val releaseHook = CompletableDeferred<Unit>()
        hooks.onSignOutHandler = { captured ->
            assertEquals("user-1", captured?.userId)
            assertNull(gateway.sessionState.value)
            hookStarted.complete(Unit)
            releaseHook.await()
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
        coordinator.onRestoreCompleted()
        hooks.events.clear()

        val signOutJob = async { coordinator.signOut() }
        hookStarted.await()
        assertNull(gateway.sessionState.value)
        assertEquals(0, gateway.signOutCalls)
        releaseHook.complete(Unit)
        logoutStarted.await()
        assertEquals(1, gateway.signOutCalls)
        releaseLogout.complete(Unit)
        signOutJob.await()

        assertNull(gateway.sessionState.value)
        assertFalse(coordinator.maintenanceNotice.value)
    }

    @Test
    fun `stale hook failure after account change does not publish notice for new account`() =
        runTest {
            val gateway = OfflineFakeSessionGateway(null)
            val hooks = RecordingHooks()
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
            coordinator.onRestoreCompleted()
            hooks.events.clear()
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            hooks.onSignedInHandler = { session ->
                if (session.userId == "user-1") {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    throw IllegalStateException("stale failure session-token")
                }
            }

            val first = offlineTestSession(userId = "user-1")
            gateway.sessionState.value = first
            val firstCall = async { coordinator.onSessionChanged(first) }
            firstStarted.await()
            val second = offlineTestSession(userId = "user-2", username = "other")
            gateway.sessionState.value = second
            val secondCall = async { coordinator.onSessionChanged(second) }
            releaseFirst.complete(Unit)
            firstCall.await()
            secondCall.await()

            assertFalse(coordinator.maintenanceNotice.value)
            assertEquals(listOf("signedIn:user-1", "switched:user-2"), hooks.events.toList())
        }

    @Test
    fun `signed out emission releases playback and purges through restore null hook`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val gateway = OfflineFakeSessionGateway(session)
        val hooks = RecordingHooks()
        val playback = LocalPlaybackAccess()
        val releases = CopyOnWriteArrayList<String>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            playback.releaseSignals.collect { releases += "release" }
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)
        coordinator.onRestoreCompleted()
        hooks.events.clear()

        gateway.sessionState.value = null
        coordinator.onSessionChanged(null)
        testScheduler.runCurrent()

        assertEquals(listOf("restore:null"), hooks.events)
        assertEquals(listOf("release"), releases)
    }

    private class RecordingHooks : OfflineSessionHooks {
        val events = CopyOnWriteArrayList<String>()
        var restoreCalls = 0
        var onRestoreHandler: suspend (Session?) -> Unit = {}
        var onSignedInHandler: suspend (Session) -> Unit = {}
        var onSignOutHandler: suspend (Session?) -> Unit = {}
        var onRetryHandler: suspend (Session?) -> Unit = {}
        var onSignOutOutcome: OfflinePurgeOutcome = OfflinePurgeOutcome(complete = true)
        var maintenanceSummary: OfflineRetrySummary = OfflineRetrySummary(0, 0)

        override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
            restoreCalls += 1
            onRestoreHandler(session)
            events += "restore:${session?.userId}"
            return activation()
        }

        override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome {
            events += "signedIn:${session.userId}"
            onSignedInHandler(session)
            return activation()
        }

        override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome {
            events += "switched:${session.userId}"
            return activation()
        }

        override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome {
            onSignOutHandler(session)
            events += "signOut:${session?.userId}"
            return OfflineSessionSignOutOutcome(onSignOutOutcome)
        }

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary {
            onRetryHandler(session)
            events += "maintenance:${session?.userId}"
            return maintenanceSummary
        }

        private fun activation(): OfflineSessionActivationOutcome = OfflineSessionActivationOutcome(
            restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
            retry = OfflineRetrySummary(0, 0),
            sync = null
        )
    }
}

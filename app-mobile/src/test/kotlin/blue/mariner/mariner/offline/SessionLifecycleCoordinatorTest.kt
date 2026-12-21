package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLifecycleCoordinatorTest {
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
    fun `sign out purges with active token before gateway sign out then runs cleanup`() = runTest {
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
            assertNotNull(gateway.sessionState.value)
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
        assertFalse(coordinator.maintenanceNotice.value)
        coordinator.clearMaintenanceNotice()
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
            return OfflineSessionSignOutOutcome(OfflinePurgeOutcome(complete = true))
        }

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary {
            events += "maintenance:${session?.userId}"
            return OfflineRetrySummary(0, 0)
        }

        private fun activation(): OfflineSessionActivationOutcome = OfflineSessionActivationOutcome(
            restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
            retry = OfflineRetrySummary(0, 0),
            sync = null
        )
    }
}

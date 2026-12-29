package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.SessionStorageException
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
        val fixture = OfflineLifecycleFixture(this, offlineTestSession())
        val cancelled = CancellationException()
        fixture.hooks.onRestoreHandler = { throw cancelled }

        val result = runCatching { fixture.coordinator.onRestoreCompleted() }

        assertEquals(cancelled, result.exceptionOrNull())
        assertFalse(fixture.coordinator.maintenanceNotice.value)
    }

    @Test
    fun `restore completes once with the current session and ignores duplicate emissions`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val fixture = OfflineLifecycleFixture(this, session)

            fixture.coordinator.onRestoreCompleted()
            fixture.coordinator.onSessionChanged(session)

            assertEquals(listOf("restore:user-1"), fixture.hooks.events)
            assertEquals(1, fixture.hooks.restoreCalls)
            assertFalse(fixture.coordinator.maintenanceNotice.value)
        }

    @Test
    fun `restore without a session calls on restore null and foreground retries maintenance`() =
        runTest {
            val fixture = OfflineLifecycleFixture(this, null)

            fixture.coordinator.onRestoreCompleted()
            fixture.coordinator.onForeground()

            assertEquals(listOf("restore:null", "maintenance:null"), fixture.hooks.events)
            assertEquals(0, fixture.gateway.restoreCalls)
        }

    @Test
    fun `session signs in and account switch releases playback before switching`() = runTest {
        val fixture = OfflineLifecycleFixture(this, null)
        fixture.restore()

        val first = offlineTestSession(userId = "user-1")
        fixture.gateway.sessionState.value = first
        fixture.coordinator.onSessionChanged(first)

        assertEquals(listOf("signedIn:user-1"), fixture.hooks.events)
        testScheduler.runCurrent()
        assertTrue(fixture.releases.isEmpty())

        val second = offlineTestSession(userId = "user-2", username = "other")
        fixture.gateway.sessionState.value = second
        fixture.coordinator.onSessionChanged(second)
        testScheduler.runCurrent()

        assertEquals(listOf("signedIn:user-1", "switched:user-2"), fixture.hooks.events)
        assertEquals(listOf("release"), fixture.releases)
    }

    @Test
    fun `sign out clears credentials first then purges captured account locally`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val fixture = OfflineLifecycleFixture(this, session)
        val order = CopyOnWriteArrayList<String>()
        fixture.hooks.onSignOutHandler = { captured ->
            assertNull(fixture.gateway.sessionState.value)
            assertEquals("user-1", captured?.userId)
            order += "hook:${captured?.userId}"
        }
        fixture.restore()

        fixture.gateway.onSignOut = { order += "gateway" }
        fixture.coordinator.signOut()
        testScheduler.runCurrent()

        assertEquals(listOf("hook:user-1", "gateway"), order)
        assertNull(fixture.gateway.sessionState.value)
        assertEquals(1, fixture.gateway.signOutCalls)
        assertEquals(listOf("release"), fixture.releases)
        assertEquals(listOf("signOut:user-1", "restore:null"), fixture.hooks.events)
    }

    @Test
    fun `stale sign out waits on coordinator lock and skips clear playback release and purge`() =
        runTest {
            val first = offlineTestSession(userId = "user-1")
            val second = offlineTestSession(userId = "user-2", username = "other")
            val fixture = OfflineLifecycleFixture(this, first)
            fixture.restore()
            val staleFence = checkNotNull(fixture.gateway.currentSignOutFence())
            val maintenanceStarted = CompletableDeferred<Unit>()
            val releaseMaintenance = CompletableDeferred<Unit>()
            fixture.hooks.onRetryHandler = {
                maintenanceStarted.complete(Unit)
                releaseMaintenance.await()
            }

            val gating = async { fixture.coordinator.onForeground() }
            maintenanceStarted.await()
            fixture.gateway.sessionState.value = second
            val staleSignOut = async { fixture.coordinator.signOut(staleFence) }
            releaseMaintenance.complete(Unit)
            gating.await()
            val accepted = staleSignOut.await()

            assertFalse(accepted)
            assertEquals(0, fixture.gateway.signOutCalls)
            assertTrue(
                fixture.hooks.events.none {
                    it.startsWith("signOut:") || it == "restore:null"
                }
            )
            assertEquals(second, fixture.gateway.sessionState.value)
            testScheduler.runCurrent()
            assertTrue(fixture.releases.isEmpty())
            assertFalse(fixture.coordinator.maintenanceNotice.value)
        }

    @Test
    fun `gateway suspending then rejecting stale sign out skips release purge and null restore`() =
        runTest {
            val first = offlineTestSession(userId = "user-1")
            val second = offlineTestSession(userId = "user-2", username = "other")
            val fixture = OfflineLifecycleFixture(this, first)
            fixture.restore()
            val staleFence = checkNotNull(fixture.gateway.currentSignOutFence())
            val signOutStarted = CompletableDeferred<Unit>()
            val releaseSignOut = CompletableDeferred<Unit>()
            fixture.gateway.beforeAcceptSignOut = {
                signOutStarted.complete(Unit)
                releaseSignOut.await()
            }

            val signOutResult = async { fixture.coordinator.signOut(staleFence) }
            signOutStarted.await()
            fixture.gateway.sessionState.value = second
            releaseSignOut.complete(Unit)
            val accepted = signOutResult.await()

            assertFalse(accepted)
            assertEquals(second, fixture.gateway.sessionState.value)
            assertTrue(
                fixture.hooks.events.none {
                    it.startsWith("signOut:") || it == "restore:null"
                }
            )
            testScheduler.runCurrent()
            assertTrue(fixture.releases.isEmpty())
            assertFalse(fixture.coordinator.maintenanceNotice.value)
        }

    @Test
    fun `cancelled pre-acceptance sign out stays retryable without stuck guard`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val fixture = OfflineLifecycleFixture(this, session)
        fixture.restore()
        val fence = checkNotNull(fixture.gateway.currentSignOutFence())
        val acceptStarted = CompletableDeferred<Unit>()
        val acceptGate = CompletableDeferred<Unit>()
        fixture.gateway.beforeAcceptSignOut = {
            acceptStarted.complete(Unit)
            acceptGate.await()
        }

        val cancelled = async { fixture.coordinator.signOut(fence) }
        acceptStarted.await()
        cancelled.cancel()
        cancelled.join()

        assertEquals(session, fixture.gateway.sessionState.value)
        assertEquals(0, fixture.gateway.signOutCalls)
        assertTrue(
            fixture.hooks.events.none {
                it.startsWith("signOut:") || it == "restore:null"
            }
        )
        testScheduler.runCurrent()
        assertTrue(fixture.releases.isEmpty())

        fixture.gateway.beforeAcceptSignOut = {}
        assertTrue(fixture.coordinator.signOut(fence))

        assertNull(fixture.gateway.sessionState.value)
        assertEquals(1, fixture.gateway.signOutCalls)
        assertEquals(listOf("signOut:user-1", "restore:null"), fixture.hooks.events)
        testScheduler.runCurrent()
        assertEquals(listOf("release"), fixture.releases)
    }

    @Test
    fun `accepted sign out completes local purge and null restore after caller cancellation`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val fixture = OfflineLifecycleFixture(this, session)
            val hookStarted = CompletableDeferred<Unit>()
            val releaseHook = CompletableDeferred<Unit>()
            fixture.hooks.onSignOutHandler = {
                hookStarted.complete(Unit)
                releaseHook.await()
            }
            fixture.restore()

            val signOutJob = launch { fixture.coordinator.signOut() }
            hookStarted.await()
            signOutJob.cancel()
            releaseHook.complete(Unit)
            signOutJob.join()

            assertNull(fixture.gateway.sessionState.value)
            assertEquals(0, fixture.gateway.signOutCalls)
            assertEquals(listOf("signOut:user-1", "restore:null"), fixture.hooks.events)
            testScheduler.runCurrent()
            assertEquals(listOf("release"), fixture.releases)
        }

    @Test
    fun `hook failure never crashes or leaks exception text and still signs out`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val fixture = OfflineLifecycleFixture(this, session)
        fixture.hooks.onRestoreHandler = { throw IllegalStateException("session-token secret") }

        fixture.coordinator.onRestoreCompleted()

        assertTrue(fixture.coordinator.maintenanceNotice.value)

        fixture.hooks.onSignOutHandler = { throw IllegalStateException("session-token secret") }
        fixture.coordinator.signOut()

        assertNull(fixture.gateway.sessionState.value)
        assertEquals(1, fixture.gateway.signOutCalls)
        assertTrue(fixture.coordinator.maintenanceNotice.value)
        fixture.coordinator.clearMaintenanceNotice()
        assertFalse(fixture.coordinator.maintenanceNotice.value)
    }

    @Test
    fun `failed local clear still releases purges and surfaces storage error after acceptance`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val fixture = OfflineLifecycleFixture(this, session)
            fixture.gateway.acceptCompletionFailure =
                SessionStorageException(IOException("storage"))
            fixture.restore()

            val error = runCatching { fixture.coordinator.signOut() }.exceptionOrNull()

            assertTrue(error is SessionStorageException)
            assertNull(fixture.gateway.sessionState.value)
            assertEquals(1, fixture.gateway.signOutCalls)
            assertEquals(listOf("signOut:user-1", "restore:null"), fixture.hooks.events)
            testScheduler.runCurrent()
            assertEquals(listOf("release"), fixture.releases)
        }

    @Test
    fun `incomplete local purge and pending foreground cleanup surface maintenance notice`() =
        runTest {
            val session = offlineTestSession(userId = "user-1")
            val fixture = OfflineLifecycleFixture(this, session)
            fixture.hooks.onSignOutOutcome = OfflinePurgeOutcome(
                complete = false,
                localCleanupPending = true
            )
            fixture.coordinator.onRestoreCompleted()

            fixture.coordinator.signOut()

            assertTrue(fixture.coordinator.maintenanceNotice.value)
            fixture.hooks.maintenanceSummary =
                OfflineRetrySummary(pendingPurges = 1, pendingItems = 0)
            fixture.coordinator.onForeground()
            assertTrue(fixture.coordinator.maintenanceNotice.value)
            fixture.hooks.maintenanceSummary = OfflineRetrySummary(0, 0)
            fixture.coordinator.onForeground()
            assertFalse(fixture.coordinator.maintenanceNotice.value)
        }

    @Test
    fun `slow hook and slow logout do not block credential clear or local purge`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val fixture = OfflineLifecycleFixture(this, session)
        val logoutStarted = CompletableDeferred<Unit>()
        val releaseLogout = CompletableDeferred<Unit>()
        fixture.gateway.onSignOut = {
            logoutStarted.complete(Unit)
            releaseLogout.await()
        }
        val hookStarted = CompletableDeferred<Unit>()
        val releaseHook = CompletableDeferred<Unit>()
        fixture.hooks.onSignOutHandler = { captured ->
            assertEquals("user-1", captured?.userId)
            assertNull(fixture.gateway.sessionState.value)
            hookStarted.complete(Unit)
            releaseHook.await()
        }
        fixture.restore()

        val signOutJob = async { fixture.coordinator.signOut() }
        hookStarted.await()
        assertNull(fixture.gateway.sessionState.value)
        assertEquals(0, fixture.gateway.signOutCalls)
        releaseHook.complete(Unit)
        logoutStarted.await()
        assertEquals(1, fixture.gateway.signOutCalls)
        releaseLogout.complete(Unit)
        signOutJob.await()

        assertNull(fixture.gateway.sessionState.value)
        assertFalse(fixture.coordinator.maintenanceNotice.value)
    }

    @Test
    fun `stale hook failure after account change does not publish notice for new account`() =
        runTest {
            val fixture = OfflineLifecycleFixture(this, null)
            fixture.restore()
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            fixture.hooks.onSignedInHandler = { session ->
                if (session.userId == "user-1") {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    throw IllegalStateException("stale failure session-token")
                }
            }

            val first = offlineTestSession(userId = "user-1")
            fixture.gateway.sessionState.value = first
            val firstCall = async { fixture.coordinator.onSessionChanged(first) }
            firstStarted.await()
            val second = offlineTestSession(userId = "user-2", username = "other")
            fixture.gateway.sessionState.value = second
            val secondCall = async { fixture.coordinator.onSessionChanged(second) }
            releaseFirst.complete(Unit)
            firstCall.await()
            secondCall.await()

            assertFalse(fixture.coordinator.maintenanceNotice.value)
            assertEquals(listOf("signedIn:user-1", "switched:user-2"), fixture.hooks.events)
        }

    @Test
    fun `signed out emission releases playback and purges through restore null hook`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val fixture = OfflineLifecycleFixture(this, session)
        fixture.restore()

        fixture.gateway.sessionState.value = null
        fixture.coordinator.onSessionChanged(null)
        testScheduler.runCurrent()

        assertEquals(listOf("restore:null"), fixture.hooks.events)
        assertEquals(listOf("release"), fixture.releases)
    }
}

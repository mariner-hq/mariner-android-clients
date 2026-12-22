package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionPersistence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.session.SessionStoreGateway
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSignOutCancellationTest {
    @Test
    fun `cancelled sign out during persistence clear still purges once and skips remote`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(loginResponse())
                server.start()
                val persistence = GatedClearPersistence(InMemorySessionPersistence())
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val gateway = SessionStoreGateway(store)
                val hooks = RecordingHooks()
                val coordinator = SessionLifecycleCoordinator(
                    gateway,
                    hooks,
                    LocalPlaybackAccess()
                )
                val address = server.url("/").toString().trimEnd('/')
                store.signIn(address, "alex", "secret")
                assertEquals("/api/v1/auth/login", server.takeRequest().target)
                coordinator.onRestoreCompleted()
                hooks.events.clear()
                val fence = checkNotNull(gateway.currentSignOutFence())

                val signOut = async { coordinator.signOut(fence) }
                persistence.clearEntered.await()
                assertNull(gateway.session.value)
                signOut.cancel()
                persistence.releaseClear.complete(Unit)

                val outcome = runCatching { signOut.await() }
                assertTrue(outcome.exceptionOrNull() is CancellationException)
                assertEquals(1, persistence.clearCount)
                assertNull(gateway.session.value)
                assertNull(persistence.read())
                assertEquals(listOf("purge:user-1", "restore:null"), hooks.events.toList())
                assertEquals(1, hooks.purgeCalls)
                assertEquals(1, hooks.restoreNullCalls)
                assertFalse(coordinator.maintenanceNotice.value)

                assertFalse(coordinator.signOut(fence))
                assertEquals(1, persistence.clearCount)
                assertEquals(1, hooks.purgeCalls)
                assertEquals(1, hooks.restoreNullCalls)
                assertEquals(1, server.requestCount)
            }
        }

    private class GatedClearPersistence(private val delegate: SessionPersistence) :
        SessionPersistence {
        val clearEntered = CompletableDeferred<Unit>()
        val releaseClear = CompletableDeferred<Unit>()
        var clearCount = 0

        override suspend fun read(): Session? = delegate.read()

        override suspend fun write(session: Session) {
            delegate.write(session)
        }

        override suspend fun clear() {
            clearCount += 1
            withContext(NonCancellable) {
                clearEntered.complete(Unit)
                releaseClear.await()
                delegate.clear()
            }
            currentCoroutineContext().ensureActive()
        }
    }

    private class RecordingHooks : OfflineSessionHooks {
        val events = CopyOnWriteArrayList<String>()
        var purgeCalls = 0
        var restoreNullCalls = 0

        override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
            if (session == null) {
                restoreNullCalls += 1
                events += "restore:null"
            }
            return activation()
        }

        override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
            activation()

        override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome =
            activation()

        override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome {
            purgeCalls += 1
            events += "purge:${session?.userId}"
            return OfflineSessionSignOutOutcome(OfflinePurgeOutcome(complete = true))
        }

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary =
            OfflineRetrySummary(0, 0)

        private fun activation(): OfflineSessionActivationOutcome = OfflineSessionActivationOutcome(
            restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
            retry = OfflineRetrySummary(0, 0),
            sync = null
        )
    }

    private fun loginResponse(): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "application/json")
        .addHeader("Set-Cookie", "mariner_session=session-token; HttpOnly; Path=/")
        .addHeader("Set-Cookie", "mariner_device=device-token; HttpOnly; Path=/")
        .body(
            """{"token":"session-token","user":{"id":"user-1","username":"alex",""" +
                """"display_name":"Alex","is_admin":true,"profile":{"id":"profile-1",""" +
                """"display_name":"Alex","kind":"standard"}}}"""
        )
        .build()
}

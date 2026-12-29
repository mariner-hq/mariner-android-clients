package blue.mariner.mariner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionSignOutResult
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.offline.OfflineSessionActivationOutcome
import blue.mariner.mariner.offline.OfflineSessionHooks
import blue.mariner.mariner.offline.OfflineSessionSignOutOutcome
import blue.mariner.mariner.offline.SessionLifecycleCoordinator
import blue.mariner.mariner.session.SessionGateway
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
class AppViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `runs restore once and shows restoring until it completes`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeSessionGateway()
        gateway.restoreHandler = { gate.await() }

        val viewModel = AppViewModel(gateway, context, coordinator(gateway))

        assertEquals(1, gateway.restoreCalls)
        assertEquals(AppUiState.Restoring, viewModel.uiState.value)

        gate.complete(Unit)

        assertEquals(AppUiState.SignedOut(null), viewModel.uiState.value)
        assertEquals(1, gateway.restoreCalls)
    }

    @Test
    fun `one notice subscription handles dismissal and recurrence for a restored account`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.restoreHandler = { gateway.setSession(session()) }
            val model = AppViewModel(gateway, context, coordinator(gateway))
            val warning = context.getString(R.string.account_storageNotSaved)
            gateway.noticeState.value = SessionNotice.SessionNotSaved
            assertEquals(warning, (model.uiState.value as AppUiState.SignedIn).noticeMessage)
            model.clearNotice()
            assertEquals(AppUiState.SignedIn("Alex"), model.uiState.value)
            gateway.noticeState.value = SessionNotice.SessionNotSaved
            assertEquals(warning, (model.uiState.value as AppUiState.SignedIn).noticeMessage)
            assertEquals(1, gateway.restoreCalls)
            assertEquals(1, gateway.clearNoticeCalls)
            assertEquals(1, gateway.noticeState.subscriptionCount.value)
        }

    @Test
    fun `maps all session notices to localized signed out messages`() = runTest {
        val cases = listOf(
            SessionNotice.SessionExpired to R.string.login_sessionExpired,
            SessionNotice.SessionNotSaved to R.string.login_sessionNotSaved,
            SessionNotice.SessionRestoreFailed to R.string.login_sessionRestoreFailed,
            SessionNotice.SignOutClearFailed to R.string.login_signOutClearFailed
        )
        for ((notice, expected) in cases) {
            val gateway = FakeSessionGateway()
            gateway.noticeState.value = notice
            val state = AppViewModel(gateway, context, coordinator(gateway)).uiState.value

            assertTrue(state is AppUiState.SignedOut)
            assertEquals(
                context.getString(expected),
                (state as AppUiState.SignedOut).noticeMessage
            )
        }
    }

    @Test
    fun `active session exposes signed in state with effective display name`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.setSession(session(displayName = null))

        val viewModel = AppViewModel(gateway, context, coordinator(gateway))

        assertEquals(AppUiState.SignedIn("alex"), viewModel.uiState.value)
        assertEquals(1, gateway.restoreCalls)
    }

    @Test
    fun `sign out clears session and tolerates storage failure notice`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.setSession(session())
        val viewModel = AppViewModel(gateway, context, coordinator(gateway))
        gateway.signOutError = SessionStorageException(IOException("storage"))
        gateway.noticeState.value = SessionNotice.SignOutClearFailed

        viewModel.signOut()

        assertEquals(1, gateway.signOutCalls)
        val state = viewModel.uiState.value
        assertTrue(state is AppUiState.SignedOut)
        assertEquals(
            context.getString(R.string.login_signOutClearFailed),
            (state as AppUiState.SignedOut).noticeMessage
        )
    }

    @Test
    fun `duplicate sign out submissions clear once and purge immediately while logout hangs`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.setSession(session())
            val releaseLogout = CompletableDeferred<Unit>()
            gateway.signOutGate = releaseLogout
            val hooks = RecordingSignOutHooks()
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
            val viewModel = AppViewModel(gateway, context, coordinator)

            viewModel.signOut()
            viewModel.signOut()

            assertNull(gateway.sessionState.value)
            assertEquals(1, gateway.signOutCalls)
            assertEquals(listOf("user-1"), hooks.signOutUsers)
            assertEquals(1, hooks.restoreNullCalls)
            assertTrue(viewModel.uiState.value is AppUiState.SignedOut)
            releaseLogout.complete(Unit)
            testScheduler.runCurrent()
            assertNull(gateway.sessionState.value)
            assertEquals(1, gateway.signOutCalls)
            assertEquals(listOf("user-1"), hooks.signOutUsers)
        }

    @Test
    fun `stale sign out after same-user re-login is rejected and fresh fence signs out`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.setSession(session())
            val staleFence = checkNotNull(gateway.currentSignOutFence())
            val hooks = RecordingSignOutHooks()
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
            val viewModel = AppViewModel(gateway, context, coordinator)

            gateway.setSession(session(displayName = "Alex"))
            val freshFence = checkNotNull(gateway.currentSignOutFence())
            assertTrue(staleFence != freshFence)

            assertFalse(viewModel.signOut(staleFence))
            assertEquals(0, gateway.signOutCalls)
            assertTrue(hooks.signOutUsers.isEmpty())
            assertTrue(gateway.sessionState.value != null)

            assertTrue(viewModel.signOut(freshFence))
            assertEquals(1, gateway.signOutCalls)
            assertEquals(listOf("user-1"), hooks.signOutUsers)
            assertEquals(1, hooks.restoreNullCalls)
            assertNull(gateway.sessionState.value)
        }

    @Test
    fun `logout hanging for first session does not block second session sign out`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.setSession(session())
        val releaseFirstLogout = CompletableDeferred<Unit>()
        gateway.userSignOutGates = mapOf("user-1" to releaseFirstLogout)
        val hooks = RecordingSignOutHooks()
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
        val viewModel = AppViewModel(gateway, context, coordinator)

        assertTrue(viewModel.signOut(checkNotNull(gateway.currentSignOutFence())))
        assertNull(gateway.sessionState.value)
        assertEquals(1, gateway.signOutCalls)
        assertEquals(listOf("user-1"), hooks.signOutUsers)
        assertEquals(1, hooks.restoreNullCalls)

        gateway.setSession(session(userId = "user-2", username = "bea", displayName = "Bea"))
        val secondFence = checkNotNull(gateway.currentSignOutFence())
        assertTrue(viewModel.signOut(secondFence))
        assertNull(gateway.sessionState.value)
        assertEquals(2, gateway.signOutCalls)
        assertEquals(listOf("user-1", "user-2"), hooks.signOutUsers)
        assertEquals(2, hooks.restoreNullCalls)
        assertTrue(viewModel.uiState.value is AppUiState.SignedOut)
        assertFalse(viewModel.signOut(secondFence))

        releaseFirstLogout.complete(Unit)
        testScheduler.runCurrent()
        assertNull(gateway.sessionState.value)
        assertEquals(2, gateway.signOutCalls)
        assertEquals(listOf("user-1", "user-2"), hooks.signOutUsers)
    }

    @Test
    fun `sign out with pending local cleanup surfaces maintenance notice until retry clears it`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.setSession(session())
            val hooks = RecordingSignOutHooks()
            hooks.signOutOutcome = OfflinePurgeOutcome(
                complete = false,
                localCleanupPending = true
            )
            val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
            val viewModel = AppViewModel(gateway, context, coordinator)

            viewModel.signOut()

            val failed = viewModel.uiState.awaitState {
                it is AppUiState.SignedOut && it.maintenanceNotice != null
            } as AppUiState.SignedOut
            assertEquals(
                context.getString(R.string.common_maintenancePendingSignedOut),
                failed.maintenanceNotice
            )
            assertEquals(listOf("user-1"), hooks.signOutUsers)
            hooks.maintenanceSummary = OfflineRetrySummary(0, 0)
            viewModel.retryMaintenance()
            val cleared = viewModel.uiState.awaitState {
                it is AppUiState.SignedOut && it.maintenanceNotice == null
            }
            assertEquals(AppUiState.SignedOut(null), cleared)
        }

    @Test
    fun `offline hook failure shows safe localized maintenance notice without token`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.setSession(session())
        val coordinator =
            SessionLifecycleCoordinator(gateway, FailingOfflineHooks(), LocalPlaybackAccess())
        val viewModel = AppViewModel(gateway, context, coordinator)

        val state = viewModel.uiState.awaitState {
            it is AppUiState.SignedIn && it.maintenanceNotice != null
        } as AppUiState.SignedIn
        val safe = context.getString(R.string.common_maintenanceFailed)
        assertEquals(safe, state.maintenanceNotice)
        assertTrue(!state.maintenanceNotice.orEmpty().contains("session-token"))

        viewModel.clearMaintenanceNotice()
        val cleared = viewModel.uiState.awaitState {
            it is AppUiState.SignedIn && it.maintenanceNotice == null
        }
        assertEquals(AppUiState.SignedIn("Alex"), cleared)
    }

    @Test
    fun `signed out maintenance failure shows localized notice and retry clears it`() = runTest {
        val gateway = FakeSessionGateway()
        var failMaintenance = true
        val hooks = object : OfflineSessionHooks {
            override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
                if (failMaintenance) throw IllegalStateException("local cleanup failed")
                return OfflineSessionActivationOutcome(
                    restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
                    retry = OfflineRetrySummary(0, 0),
                    sync = null
                )
            }

            override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
                onRestore(session)

            override suspend fun onAccountSwitched(
                session: Session
            ): OfflineSessionActivationOutcome = onRestore(session)

            override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome =
                OfflineSessionSignOutOutcome(OfflinePurgeOutcome(complete = true))

            override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary {
                if (failMaintenance) throw IllegalStateException("local cleanup failed")
                return OfflineRetrySummary(0, 0)
            }
        }
        val coordinator = SessionLifecycleCoordinator(gateway, hooks, LocalPlaybackAccess())
        val viewModel = AppViewModel(gateway, context, coordinator)

        val failed = viewModel.uiState.awaitState {
            it is AppUiState.SignedOut && it.maintenanceNotice != null
        } as AppUiState.SignedOut
        assertEquals(
            context.getString(R.string.common_maintenancePendingSignedOut),
            failed.maintenanceNotice
        )
        failMaintenance = false
        viewModel.retryMaintenance()
        val cleared = viewModel.uiState.awaitState {
            it is AppUiState.SignedOut && it.maintenanceNotice == null
        }
        assertEquals(AppUiState.SignedOut(null), cleared)
    }

    @Test
    fun `clear notice hides the current notice until a new notice arrives`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.noticeState.value = SessionNotice.SessionExpired
        val viewModel = AppViewModel(gateway, context, coordinator(gateway))
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            (viewModel.uiState.value as AppUiState.SignedOut).noticeMessage
        )

        viewModel.clearNotice()
        assertEquals(AppUiState.SignedOut(null), viewModel.uiState.value)

        gateway.noticeState.value = SessionNotice.SessionRestoreFailed
        assertEquals(
            context.getString(R.string.login_sessionRestoreFailed),
            (viewModel.uiState.value as AppUiState.SignedOut).noticeMessage
        )
    }

    @Test
    fun `signed in storage notices are surfaced acknowledged and replaced`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.setSession(session())
        gateway.noticeState.value = SessionNotice.SessionNotSaved

        val viewModel = AppViewModel(gateway, context, coordinator(gateway))

        val signedIn = viewModel.uiState.value as AppUiState.SignedIn
        assertEquals(context.getString(R.string.account_storageNotSaved), signedIn.noticeMessage)
        assertEquals(0, gateway.clearNoticeCalls)

        viewModel.clearNotice()
        val cleared = viewModel.uiState.value as AppUiState.SignedIn
        assertTrue(cleared.noticeMessage == null)
        assertEquals(1, gateway.clearNoticeCalls)
        assertTrue(gateway.noticeState.value == null)

        gateway.noticeState.value = SessionNotice.SessionRestoreFailed
        val refreshed = viewModel.uiState.value as AppUiState.SignedIn
        assertEquals(
            context.getString(R.string.account_storageRefreshFailed),
            refreshed.noticeMessage
        )
    }

    private fun coordinator(gateway: SessionGateway): SessionLifecycleCoordinator =
        SessionLifecycleCoordinator(gateway, RecordingOfflineHooks(), LocalPlaybackAccess())

    private fun session(
        userId: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex"
    ): Session = Session(
        serverUrl = "https://media.example.com",
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = userId,
        username = username,
        displayName = displayName
    )

    private class RecordingOfflineHooks : OfflineSessionHooks {
        override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome =
            OfflineSessionActivationOutcome(
                restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
                retry = OfflineRetrySummary(0, 0),
                sync = null
            )

        override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
            onRestore(session)

        override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome =
            onRestore(session)

        override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome =
            OfflineSessionSignOutOutcome(OfflinePurgeOutcome(complete = true))

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary =
            OfflineRetrySummary(0, 0)
    }

    private class FailingOfflineHooks : OfflineSessionHooks {
        override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome =
            throw IllegalStateException("session-token secret")

        override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
            throw IllegalStateException("session-token secret")

        override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome =
            throw IllegalStateException("session-token secret")

        override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome =
            OfflineSessionSignOutOutcome(null)

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary =
            throw IllegalStateException("session-token secret")
    }

    private class RecordingSignOutHooks : OfflineSessionHooks {
        val signOutUsers = mutableListOf<String?>()
        var restoreNullCalls = 0
        var signOutOutcome = OfflinePurgeOutcome(complete = true)
        var maintenanceSummary = OfflineRetrySummary(0, 0)

        override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
            if (session == null) restoreNullCalls += 1
            return activation()
        }

        override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
            activation()

        override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome =
            activation()

        override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome {
            signOutUsers += session?.userId
            return OfflineSessionSignOutOutcome(signOutOutcome)
        }

        override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary =
            maintenanceSummary

        private fun activation(): OfflineSessionActivationOutcome = OfflineSessionActivationOutcome(
            restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
            retry = OfflineRetrySummary(0, 0),
            sync = null
        )
    }

    private class FakeSessionGateway : SessionGateway {
        val sessionState = MutableStateFlow<Session?>(null)
        val noticeState = MutableStateFlow<SessionNotice?>(null)
        private val fenceState = MutableStateFlow<SessionSignOutFence?>(null)
        override val session: StateFlow<Session?> = sessionState
        override val notice: StateFlow<SessionNotice?> = noticeState
        override val signOutFence: Flow<SessionSignOutFence?> = fenceState
        override fun currentSignOutFence(): SessionSignOutFence? = fenceState.value

        var restoreCalls = 0
        var signOutCalls = 0
        var clearNoticeCalls = 0
        var restoreHandler: suspend () -> Unit = {}
        var signOutError: SessionStorageException? = null
        var signOutGate: CompletableDeferred<Unit>? = null
        var userSignOutGates: Map<String, CompletableDeferred<Unit>> = emptyMap()
        private var generation = 0L

        fun setSession(session: Session?) {
            generation += 1
            sessionState.value = session
            fenceState.value = session?.let { SessionSignOutFence.from(it, generation) }
        }

        override fun authenticatedClient(): MarinerApiClient? = null

        override suspend fun restore() {
            restoreCalls += 1
            restoreHandler()
        }

        override suspend fun signIn(serverAddress: String, username: String, password: String) {
            // Not used by shell tests.
        }

        override suspend fun signOut() {
            val current = sessionState.value
            signOutCalls += 1
            sessionState.value = null
            fenceState.value = null
            (current?.userId?.let(userSignOutGates::get) ?: signOutGate)?.await()
            signOutError?.let { error ->
                noticeState.value = SessionNotice.SignOutClearFailed
                throw error
            }
        }

        override suspend fun acceptSignOut(fence: SessionSignOutFence): SessionSignOutResult {
            if (fenceState.value != fence) return SessionSignOutResult.Stale
            val current = sessionState.value
            signOutCalls += 1
            sessionState.value = null
            fenceState.value = null
            val gate = current?.userId?.let(userSignOutGates::get) ?: signOutGate
            val error = signOutError
            if (error != null) noticeState.value = SessionNotice.SignOutClearFailed
            return SessionSignOutResult.accepted(
                outgoing = current,
                completionFailure = error,
                remoteLogout = { gate?.await() }
            )
        }

        override suspend fun handleUnauthorized() {
            sessionState.value = null
            fenceState.value = null
            noticeState.value = SessionNotice.SessionExpired
        }

        override suspend fun applyProfile(
            profile: UserProfile,
            expectedProfileId: String
        ): Boolean = false

        override fun clearNotice() {
            clearNoticeCalls += 1
            noticeState.value = null
        }
    }
}

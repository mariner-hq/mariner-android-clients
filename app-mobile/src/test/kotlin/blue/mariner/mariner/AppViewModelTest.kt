package blue.mariner.mariner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.session.SessionGateway
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

        val viewModel = AppViewModel(gateway, context)

        assertEquals(1, gateway.restoreCalls)
        assertEquals(AppUiState.Restoring, viewModel.uiState.value)

        gate.complete(Unit)

        assertEquals(AppUiState.SignedOut(null), viewModel.uiState.value)
        assertEquals(1, gateway.restoreCalls)
    }

    @Test
    fun `maps expired and persistence notices to localized signed out messages`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.noticeState.value = SessionNotice.SessionExpired
        val expiredViewModel = AppViewModel(gateway, context)

        val expiredState = expiredViewModel.uiState.value
        assertTrue(expiredState is AppUiState.SignedOut)
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            (expiredState as AppUiState.SignedOut).noticeMessage
        )

        val failedGateway = FakeSessionGateway()
        failedGateway.noticeState.value = SessionNotice.PersistenceFailed
        val failedViewModel = AppViewModel(failedGateway, context)

        val failedState = failedViewModel.uiState.value
        assertTrue(failedState is AppUiState.SignedOut)
        assertEquals(
            context.getString(R.string.login_sessionNotSaved),
            (failedState as AppUiState.SignedOut).noticeMessage
        )
    }

    @Test
    fun `active session exposes signed in state with effective display name`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.sessionState.value = session(displayName = null)

        val viewModel = AppViewModel(gateway, context)

        assertEquals(AppUiState.SignedIn("alex"), viewModel.uiState.value)
        assertEquals(1, gateway.restoreCalls)
    }

    @Test
    fun `sign out clears session and tolerates storage failure notice`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.sessionState.value = session()
        val viewModel = AppViewModel(gateway, context)
        gateway.signOutError = SessionStorageException(IOException("storage"))
        gateway.noticeState.value = SessionNotice.PersistenceFailed

        viewModel.signOut()

        assertEquals(1, gateway.signOutCalls)
        val state = viewModel.uiState.value
        assertTrue(state is AppUiState.SignedOut)
        assertEquals(
            context.getString(R.string.login_sessionNotSaved),
            (state as AppUiState.SignedOut).noticeMessage
        )
    }

    @Test
    fun `clear notice hides the current notice until a new notice arrives`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.noticeState.value = SessionNotice.SessionExpired
        val viewModel = AppViewModel(gateway, context)
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            (viewModel.uiState.value as AppUiState.SignedOut).noticeMessage
        )

        viewModel.clearNotice()
        assertEquals(AppUiState.SignedOut(null), viewModel.uiState.value)

        gateway.noticeState.value = SessionNotice.PersistenceFailed
        assertEquals(
            context.getString(R.string.login_sessionNotSaved),
            (viewModel.uiState.value as AppUiState.SignedOut).noticeMessage
        )
    }

    private fun session(displayName: String? = "Alex"): Session = Session(
        serverUrl = "https://media.example.com",
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = "alex",
        displayName = displayName
    )

    private class FakeSessionGateway : SessionGateway {
        val sessionState = MutableStateFlow<Session?>(null)
        val noticeState = MutableStateFlow<SessionNotice?>(null)
        override val session: StateFlow<Session?> = sessionState
        override val notice: StateFlow<SessionNotice?> = noticeState

        var restoreCalls = 0
        var signOutCalls = 0
        var restoreHandler: suspend () -> Unit = {}
        var signOutError: SessionStorageException? = null

        override fun authenticatedClient(): MarinerApiClient? = null

        override suspend fun restore() {
            restoreCalls += 1
            restoreHandler()
        }

        override suspend fun signIn(serverAddress: String, username: String, password: String) {
            // Not used by shell tests.
        }

        override suspend fun signOut() {
            signOutCalls += 1
            sessionState.value = null
            signOutError?.let { error ->
                noticeState.value = SessionNotice.PersistenceFailed
                throw error
            }
        }

        override suspend fun handleUnauthorized() {
            sessionState.value = null
            noticeState.value = SessionNotice.SessionExpired
        }
    }
}

package blue.mariner.mariner.login

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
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
class LoginViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `fresh install starts with empty server address and disabled connect`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())

        val state = viewModel.uiState.value
        assertEquals("", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertFalse(state.isCleartextRemote)
        assertNull(state.errorMessage)
    }

    @Test
    fun `remembered server address is restored once and flags cleartext remote hosts`() = runTest {
        val preferences = InMemoryServerAddressPreferences("  media.example.com  ")
        val viewModel = createViewModel(FakeSessionGateway(), preferences)

        val state = viewModel.uiState.value
        assertEquals("http://media.example.com", state.serverAddress)
        assertTrue(state.isCleartextRemote)

        viewModel.onServerAddressChange("http://localhost:8096")
        assertFalse(viewModel.uiState.value.isCleartextRemote)

        viewModel.onServerAddressChange("https://media.example.com")
        assertFalse(viewModel.uiState.value.isCleartextRemote)
    }

    @Test
    fun `missing fields show validation message without calling sign in`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.onServerAddressChange("https://media.example.com")

        viewModel.submit()

        assertEquals(
            context.getString(R.string.login_missingFields),
            viewModel.uiState.value.errorMessage
        )
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `successful sign in submits trimmed fields, clears password and updates session`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.signInHandler = { server, username, _ ->
                gateway.sessionState.value = session(server, username)
            }
            val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
            viewModel.onServerAddressChange("  https://media.example.com  ")
            viewModel.onUsernameChange("  alex  ")
            viewModel.onPasswordChange("secret")
            assertTrue(viewModel.uiState.value.canSubmit)

            viewModel.submit()

            assertEquals(
                listOf(Triple("https://media.example.com", "alex", "secret")),
                gateway.signInCalls
            )
            assertTrue(gateway.sessionState.value != null)
            val state = viewModel.uiState.value
            assertFalse(state.isSubmitting)
            assertEquals("", state.password)
            assertNull(state.errorMessage)
            assertNull(state.noticeMessage)
        }

    @Test
    fun `server errors map to localized messages without exposing server prose`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "invalid username or password")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_invalidCredentialsFallback),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(viewModel.uiState.value.errorMessage.orEmpty().contains("invalid username"))
        assertNull(viewModel.uiState.value.noticeMessage)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(429, "slow down")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_rateLimited),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(viewModel.uiState.value.errorMessage.orEmpty().contains("slow down"))

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(500, "server busy")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(viewModel.uiState.value.errorMessage.orEmpty().contains("server busy"))

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(403, "forbidden prose")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(viewModel.uiState.value.errorMessage.orEmpty().contains("forbidden"))
    }

    @Test
    fun `state toString redacts a non empty password while typing submitting and failed`() =
        runTest {
            val gateway = FakeSessionGateway()
            val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
            val secret = "very-secret-password"
            viewModel.onPasswordChange(secret)
            assertFalse(viewModel.uiState.value.toString().contains(secret))

            val signInStarted = CompletableDeferred<Unit>()
            val releaseSignIn = CompletableDeferred<Unit>()
            gateway.signInHandler = { _, _, _ ->
                signInStarted.complete(Unit)
                releaseSignIn.await()
                throw MarinerError.Server(401, "invalid username or password")
            }
            viewModel.onServerAddressChange("https://media.example.com")
            viewModel.onUsernameChange("alex")
            viewModel.submit()
            assertTrue(signInStarted.isCompleted)
            assertTrue(viewModel.uiState.value.isSubmitting)
            assertFalse(viewModel.uiState.value.toString().contains(secret))

            releaseSignIn.complete(Unit)
            assertFalse(viewModel.uiState.value.isSubmitting)
            assertEquals(
                context.getString(R.string.errors_invalidCredentialsFallback),
                viewModel.uiState.value.errorMessage
            )
            assertFalse(viewModel.uiState.value.toString().contains(secret))
        }

    @Test
    fun `invalid server address maps to localized invalid server message`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { address, _, _ ->
            throw MarinerError.InvalidServerAddress(address)
        }
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        viewModel.submit()

        assertEquals(
            context.getString(R.string.login_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `network and decoding failures map to localized errors without protocol text`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(ConnectException("connection refused"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_connect),
            viewModel.uiState.value.errorMessage
        )

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(SocketTimeoutException("read timed out"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_timeout),
            viewModel.uiState.value.errorMessage
        )

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(SSLHandshakeException("bad cert"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_tlsHint),
            viewModel.uiState.value.errorMessage
        )

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Decoding(IllegalArgumentException("bad json"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
        assertFalse(
            viewModel.uiState.value.errorMessage.orEmpty().contains("bad json")
        )
    }

    @Test
    fun `unauthorized error surfaces expiry notice instead of form error`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        viewModel.submit()

        assertEquals(
            context.getString(R.string.login_sessionExpired),
            viewModel.uiState.value.noticeMessage
        )
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `persistence failure clears password and never leaks secrets in notice`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { _, _, _ ->
            gateway.noticeState.value = SessionNotice.SessionNotSaved
            throw SessionStorageException(IOException("disk full"))
        }
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        viewModel.submit()

        val state = viewModel.uiState.value
        assertEquals(context.getString(R.string.login_sessionNotSaved), state.noticeMessage)
        assertNull(state.errorMessage)
        assertEquals("", state.password)
        assertFalse(state.isSubmitting)
        assertFalse(state.toString().contains("secret"))
    }

    @Test
    fun `editing any field clears transient error and notice`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.submit()
        assertEquals(
            context.getString(R.string.login_missingFields),
            viewModel.uiState.value.errorMessage
        )

        viewModel.onServerAddressChange("https://media.example.com")
        assertNull(viewModel.uiState.value.errorMessage)

        gateway.signInHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")
        viewModel.submit()
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            viewModel.uiState.value.noticeMessage
        )

        viewModel.onPasswordChange("new-secret")
        assertNull(viewModel.uiState.value.noticeMessage)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    private fun createViewModel(
        gateway: FakeSessionGateway,
        preferences: ServerAddressPreferences
    ): LoginViewModel = LoginViewModel(
        sessionGateway = gateway,
        serverAddressPreferences = preferences,
        context = context,
        errorMessages = MarinerErrorMessages(context)
    )

    private fun fillForm(viewModel: LoginViewModel) {
        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")
    }

    private fun session(server: String, username: String): Session = Session(
        serverUrl = server,
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = username,
        displayName = "Alex"
    )

    private class FakeSessionGateway : SessionGateway {
        val sessionState = MutableStateFlow<Session?>(null)
        val noticeState = MutableStateFlow<SessionNotice?>(null)
        override val session: StateFlow<Session?> = sessionState
        override val notice: StateFlow<SessionNotice?> = noticeState

        val signInCalls = mutableListOf<Triple<String, String, String>>()
        var signInHandler: suspend (String, String, String) -> Unit = { _, _, _ -> }

        override fun authenticatedClient(): MarinerApiClient? = null

        override suspend fun restore() {
            // Not used by login form tests.
        }

        override suspend fun signIn(serverAddress: String, username: String, password: String) {
            signInCalls += Triple(serverAddress, username, password)
            signInHandler(serverAddress, username, password)
        }

        override suspend fun signOut() {
            sessionState.value = null
        }

        override suspend fun handleUnauthorized() {
            sessionState.value = null
            noticeState.value = SessionNotice.SessionExpired
        }

        override suspend fun applyProfile(
            profile: UserProfile,
            expectedProfileId: String
        ): Boolean = false
    }
}

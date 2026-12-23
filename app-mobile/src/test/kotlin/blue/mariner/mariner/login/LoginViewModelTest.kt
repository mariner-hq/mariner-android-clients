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
    fun `editable address stays as entered while summary and diagnostics avoid secrets`() =
        runTest {
            val preferences = InMemoryServerAddressPreferences()
            val viewModel = createViewModel(FakeSessionGateway(), preferences)
            val raw = "media.example.com:7797/mount/?token=query-secret#fragment-secret"
            viewModel.onServerAddressChange(raw)
            viewModel.onUsernameChange("alex-sensitive")
            viewModel.onPasswordChange("password-secret")

            val state = viewModel.uiState.value
            assertEquals(raw, state.serverAddress)
            assertTrue(state.isCleartextRemote)
            assertEquals(
                "http://media.example.com:7797/mount",
                LoginFlow.displayServerAddress(state)
            )
            assertEquals(
                "http://media.example.com:7797/mount",
                LoginFlow.cleartextWarningAddress(state)
            )
            val diagnostic = state.toString()
            assertFalse(diagnostic.contains("query-secret"))
            assertFalse(diagnostic.contains("fragment-secret"))
            assertFalse(diagnostic.contains("media.example.com"))
            assertFalse(diagnostic.contains("alex-sensitive"))
            assertFalse(diagnostic.contains("password-secret"))

            val userInfo = "https://user:secret@media.example.com/mount?token=hidden#fragment"
            viewModel.onServerAddressChange(userInfo)
            val invalid = viewModel.uiState.value
            assertEquals(userInfo, invalid.serverAddress)
            assertFalse(invalid.isCleartextRemote)
            assertNull(LoginFlow.displayServerAddress(invalid))
            assertNull(LoginFlow.cleartextWarningAddress(invalid))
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
        assertEquals(LoginField.Username, viewModel.uiState.value.failureTarget)
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `successful sign in submits trimmed fields clears credentials and keeps only server`() =
        runTest {
            val gateway = FakeSessionGateway()
            val preferences = RecordingServerAddressPreferences()
            gateway.signInHandler = { server, username, _ ->
                preferences.remember(server)
                gateway.sessionState.value = session(server, username)
            }
            val viewModel = createViewModel(gateway, preferences)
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
            assertEquals("  https://media.example.com  ", state.serverAddress)
            assertEquals("", state.username)
            assertEquals("", state.password)
            assertFalse(state.canSubmit)
            assertNull(state.errorMessage)
            assertNull(state.noticeMessage)
            assertNull(state.failureTarget)
            assertEquals(listOf("https://media.example.com"), preferences.remembered)
        }

    @Test
    fun `credentials remain while sign in is in flight and clear once it succeeds`() = runTest {
        val gateway = FakeSessionGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.signInHandler = { server, username, _ ->
            started.complete(Unit)
            release.await()
            gateway.sessionState.value = session(server, username)
        }
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        viewModel.submit()
        assertTrue(started.isCompleted)
        val submitting = viewModel.uiState.value
        assertTrue(submitting.isSubmitting)
        assertEquals("alex", submitting.username)
        assertEquals("secret", submitting.password)
        assertFalse(submitting.canSubmit)

        release.complete(Unit)
        val done = viewModel.uiState.value
        assertFalse(done.isSubmitting)
        assertEquals("https://media.example.com", done.serverAddress)
        assertEquals("", done.username)
        assertEquals("", done.password)
        assertFalse(done.canSubmit)
    }

    @Test
    fun `credential failure keeps username and password for retry`() = runTest {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "invalid username or password")
        }
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        viewModel.submit()

        val state = viewModel.uiState.value
        assertEquals(
            context.getString(R.string.errors_invalidCredentialsFallback),
            state.errorMessage
        )
        assertEquals(LoginField.Password, state.failureTarget)
        assertEquals("alex", state.username)
        assertEquals("secret", state.password)
        assertTrue(state.canSubmit)
    }

    @Test
    fun `same view model stays server only across sign out and session expiry`() = runTest {
        val gateway = FakeSessionGateway()
        val preferences = RecordingServerAddressPreferences()
        gateway.signInHandler = { server, username, _ ->
            preferences.remember(server)
            gateway.sessionState.value = session(server, username)
        }
        val viewModel = createViewModel(gateway, preferences)
        fillForm(viewModel)
        viewModel.submit()
        assertServerOnly(viewModel.uiState.value)

        gateway.signOut()
        assertNull(gateway.sessionState.value)
        assertServerOnly(viewModel.uiState.value)

        fillForm(viewModel)
        viewModel.submit()
        assertServerOnly(viewModel.uiState.value)
        gateway.handleUnauthorized()
        assertEquals(SessionNotice.SessionExpired, gateway.noticeState.value)
        assertNull(gateway.sessionState.value)
        assertServerOnly(viewModel.uiState.value)

        val fresh = createViewModel(FakeSessionGateway(), preferences)
        val restored = fresh.uiState.value
        assertEquals("https://media.example.com", restored.serverAddress)
        assertEquals("", restored.username)
        assertEquals("", restored.password)
        assertEquals(
            listOf("https://media.example.com", "https://media.example.com"),
            preferences.remembered
        )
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
            viewModel.onServerAddressChange("https://media.example.com")
            viewModel.onUsernameChange("alex")
            viewModel.onPasswordChange(secret)
            assertFalse(viewModel.uiState.value.toString().contains(secret))

            val signInStarted = CompletableDeferred<Unit>()
            val releaseSignIn = CompletableDeferred<Unit>()
            gateway.signInHandler = { _, _, _ ->
                signInStarted.complete(Unit)
                releaseSignIn.await()
                throw MarinerError.Server(401, "invalid username or password")
            }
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
        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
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
    fun `return to server clears credential errors while keeping genuine server guidance`() =
        runTest {
            val gateway = FakeSessionGateway()
            gateway.signInHandler = { _, _, _ ->
                throw MarinerError.Server(401, "invalid username or password")
            }
            val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
            fillForm(viewModel)
            viewModel.submit()
            assertEquals(
                context.getString(R.string.errors_invalidCredentialsFallback),
                viewModel.uiState.value.errorMessage
            )
            assertEquals(LoginField.Password, viewModel.uiState.value.failureTarget)

            viewModel.onReturnToServer()

            val cleared = viewModel.uiState.value
            assertNull(cleared.errorMessage)
            assertNull(cleared.failureTarget)
            assertEquals("https://media.example.com", cleared.serverAddress)
            assertEquals("alex", cleared.username)
            assertEquals("secret", cleared.password)

            viewModel.onServerAddressChange("ftp://media.example.com")
            viewModel.submit()
            assertEquals(
                context.getString(R.string.login_invalidServer),
                viewModel.uiState.value.errorMessage
            )
            assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)

            viewModel.onReturnToServer()

            assertEquals(
                context.getString(R.string.login_invalidServer),
                viewModel.uiState.value.errorMessage
            )
            assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)

            viewModel.onServerAddressChange("https://media.example.com")
            viewModel.onPasswordChange("secret")
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
            viewModel.submit()
            val notice = viewModel.uiState.value.noticeMessage
            assertEquals(context.getString(R.string.login_sessionExpired), notice)
            viewModel.onReturnToServer()
            assertEquals(notice, viewModel.uiState.value.noticeMessage)
        }

    @Test
    fun `return to server clears missing field validation error targeting credentials`() = runTest {
        val viewModel = createViewModel(FakeSessionGateway(), InMemoryServerAddressPreferences())
        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.submit()
        assertEquals(LoginField.Username, viewModel.uiState.value.failureTarget)

        viewModel.onReturnToServer()

        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)
    }

    @Test
    fun `editing any field clears transient error and notice`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.submit()
        assertEquals(
            context.getString(R.string.login_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)

        viewModel.onServerAddressChange("https://media.example.com")
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)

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

    @Test
    fun `continue from server validates with production rules without network calls`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())

        listOf(
            "ftp://media.example.com",
            "https://user:secret@media.example.com",
            "https://"
        ).forEach { address ->
            viewModel.onServerAddressChange(address)
            assertFalse(viewModel.onContinueFromServer())
            assertEquals(
                context.getString(R.string.login_invalidServer),
                viewModel.uiState.value.errorMessage
            )
            assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
            assertTrue(gateway.signInCalls.isEmpty())
        }

        viewModel.onServerAddressChange("media.example.com:8096")
        assertTrue(viewModel.onContinueFromServer())
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)
        assertTrue(gateway.signInCalls.isEmpty())
    }

    @Test
    fun `submit rejects invalid address before missing credentials and targets server`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.onServerAddressChange("ftp://media.example.com")

        viewModel.submit()

        assertEquals(
            context.getString(R.string.login_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `missing password targets password after a valid server`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.onUsernameChange("alex")

        viewModel.submit()

        assertEquals(
            context.getString(R.string.login_missingFields),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(LoginField.Password, viewModel.uiState.value.failureTarget)
        assertTrue(gateway.signInCalls.isEmpty())
    }

    @Test
    fun `dns failure targets server while wrong credentials stay at credentials`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(java.net.UnknownHostException("typo.example.com"))
        }
        viewModel.submit()

        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
        assertEquals(
            context.getString(R.string.errors_connect),
            viewModel.uiState.value.errorMessage
        )

        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.onPasswordChange("secret")
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "invalid username or password")
        }
        viewModel.submit()

        assertEquals(LoginField.Password, viewModel.uiState.value.failureTarget)
        assertEquals(
            context.getString(R.string.errors_invalidCredentialsFallback),
            viewModel.uiState.value.errorMessage
        )
    }

    @Test
    fun `connect and timeout failures target server for address correction`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        fillForm(viewModel)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(ConnectException("connection refused"))
        }
        viewModel.submit()
        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(SocketTimeoutException("read timed out"))
        }
        viewModel.submit()
        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
    }

    @Test
    fun `server change clears password only when normalized server changes`() = runTest {
        val gateway = FakeSessionGateway()
        val viewModel = createViewModel(gateway, InMemoryServerAddressPreferences())
        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")

        viewModel.onServerAddressChange("  https://media.example.com/  ")
        assertEquals("secret", viewModel.uiState.value.password)

        viewModel.onServerAddressChange("https://other.example.com")
        assertEquals("", viewModel.uiState.value.password)
        assertEquals("https://other.example.com", viewModel.uiState.value.serverAddress)
        assertEquals("alex", viewModel.uiState.value.username)

        viewModel.onPasswordChange("other-secret")
        viewModel.onServerAddressChange("not a url")
        assertEquals("", viewModel.uiState.value.password)
    }

    @Test
    fun `late remembered address never overwrites edits or clearing`() = runTest {
        val preferences = DeferredServerAddressPreferences()
        val viewModel = createViewModel(FakeSessionGateway(), preferences)

        viewModel.onServerAddressChange("https://typed.example.com")
        preferences.result.complete("https://remembered.example.com")
        testScheduler.advanceUntilIdle()
        assertEquals("https://typed.example.com", viewModel.uiState.value.serverAddress)

        val cleared = DeferredServerAddressPreferences()
        val clearedViewModel = createViewModel(FakeSessionGateway(), cleared)
        clearedViewModel.onServerAddressChange("")
        cleared.result.complete("https://remembered.example.com")
        testScheduler.advanceUntilIdle()
        assertEquals("", clearedViewModel.uiState.value.serverAddress)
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

    private fun assertServerOnly(state: LoginUiState) {
        assertEquals("https://media.example.com", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertNull(state.errorMessage)
        assertNull(state.noticeMessage)
        assertNull(state.failureTarget)
    }

    private fun session(server: String, username: String): Session = Session(
        serverUrl = server,
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = username,
        displayName = "Alex"
    )

    private class RecordingServerAddressPreferences : ServerAddressPreferences {
        private val delegate = InMemoryServerAddressPreferences()
        val remembered = mutableListOf<String>()

        override suspend fun restore(): String? = delegate.restore()

        override suspend fun remember(serverAddress: String): String? {
            remembered += serverAddress
            return delegate.remember(serverAddress)
        }

        override suspend fun clear() {
            delegate.clear()
        }
    }

    private class DeferredServerAddressPreferences : ServerAddressPreferences {
        val result = CompletableDeferred<String?>()

        override suspend fun restore(): String? = result.await()

        override suspend fun remember(serverAddress: String): String? = null

        override suspend fun clear() {}
    }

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

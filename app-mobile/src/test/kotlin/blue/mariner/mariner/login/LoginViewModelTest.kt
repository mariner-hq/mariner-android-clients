package blue.mariner.mariner.login

import android.content.Context
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.DeferredServerAddressPreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.core.testing.RecordingServerAddressPreferences
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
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

    private val serverAddress = "https://media.example.com"
    private val gateway = LoginSessionFixture()
    private val viewModel by lazy { gateway.createViewModel() }

    @Test
    fun `fresh install starts with empty server address and disabled connect`() = runTest {
        val state = viewModel.uiState.value
        assertClearedCredentials(state, address = "")
        assertFalse(state.canSubmit)
        assertFalse(state.isCleartextRemote)
        assertNull(state.errorMessage)
    }

    @Test
    fun `remembered server address is restored once and flags cleartext remote hosts`() = runTest {
        val preferences = InMemoryServerAddressPreferences("  media.example.com  ")
        val viewModel = gateway.createViewModel(preferences)

        val state = viewModel.uiState.value
        assertEquals("http://media.example.com", state.serverAddress)
        assertTrue(state.isCleartextRemote)

        viewModel.onServerAddressChange("http://localhost:8096")
        assertFalse(viewModel.uiState.value.isCleartextRemote)

        viewModel.onServerAddressChange(serverAddress)
        assertFalse(viewModel.uiState.value.isCleartextRemote)
    }

    @Test
    fun `editable address stays as entered while summary and diagnostics avoid secrets`() =
        runTest {
            val raw = "media.example.com:7797/mount/?token=query-secret#fragment-secret"
            fillForm(address = raw, username = "alex-sensitive", password = "password-secret")

            val state = viewModel.uiState.value
            assertTrue(state.serverAddress == raw)
            assertTrue(state.isCleartextRemote)
            val sanitized = "http://media.example.com:7797/mount"
            assertTrue(LoginFlow.displayServerAddress(state) == sanitized)
            assertTrue(LoginFlow.cleartextWarningAddress(state) == sanitized)
            state.assertRedacted(
                "query-secret",
                "fragment-secret",
                "media.example.com",
                "alex-sensitive",
                "password-secret"
            )

            val userInfo = "https://user:secret@media.example.com/mount?token=hidden#fragment"
            viewModel.onServerAddressChange(userInfo)
            val invalid = viewModel.uiState.value
            assertTrue(invalid.serverAddress == userInfo)
            assertFalse(invalid.isCleartextRemote)
            assertTrue(LoginFlow.displayServerAddress(invalid) == null)
            assertTrue(LoginFlow.cleartextWarningAddress(invalid) == null)
        }

    @Test
    fun `missing fields show validation message without calling sign in`() = runTest {
        viewModel.onServerAddressChange(serverAddress)

        viewModel.submit()

        assertFieldError(R.string.login_missingFields, LoginField.Username)
        assertEquals(0, gateway.signInCalls)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `successful sign in submits trimmed fields clears credentials and keeps only server`() =
        runTest {
            val preferences = RecordingServerAddressPreferences()
            gateway.signInHandler = { server, username, password ->
                assertEquals(serverAddress, server)
                assertTrue(username == "alex")
                assertTrue(password == "secret")
                preferences.remember(server)
                gateway.sessionState.value = session(server, username)
            }
            val viewModel = gateway.createViewModel(preferences)
            val untrimmed = "  $serverAddress  "
            fillForm(viewModel, address = untrimmed, username = "  alex  ")
            assertTrue(viewModel.uiState.value.canSubmit)

            viewModel.submit()

            assertEquals(1, gateway.signInCalls)
            assertTrue(gateway.sessionState.value != null)
            val state = viewModel.uiState.value
            assertFalse(state.isSubmitting)
            assertServerOnly(state, untrimmed)
            assertEquals(listOf(serverAddress), preferences.remembered)
        }

    @Test
    fun `credentials remain while sign in is in flight and clear once it succeeds`() = runTest {
        fillForm()
        val release = submitAndPause { server, username ->
            gateway.sessionState.value = session(server, username)
        }
        val submitting = viewModel.uiState.value
        assertTrue(submitting.isSubmitting)
        assertTrue(submitting.username == "alex")
        assertTrue(submitting.password == "secret")
        assertFalse(submitting.canSubmit)
        assertFalse(viewModel.onContinueFromServer())
        viewModel.submit()
        assertEquals(1, gateway.signInCalls)
        assertEquals(submitting, viewModel.uiState.value)

        release.complete(Unit)
        val done = viewModel.uiState.value
        assertFalse(done.isSubmitting)
        assertClearedCredentials(done)
        assertFalse(done.canSubmit)
    }

    @Test
    fun `credential failure keeps username and password for retry`() = runTest {
        gateway.signInHandler = { _, _, _ -> throw invalidCredentials() }
        fillForm()

        viewModel.submit()

        val state = viewModel.uiState.value
        assertFieldError(R.string.errors_invalidCredentialsFallback, LoginField.Password)
        assertTrue(state.username == "alex")
        assertTrue(state.password == "secret")
        assertTrue(state.canSubmit)
    }

    @Test
    fun `same view model stays server only across sign out and session expiry`() = runTest {
        val preferences = RecordingServerAddressPreferences()
        gateway.signInHandler = { server, username, _ ->
            preferences.remember(server)
            gateway.sessionState.value = session(server, username)
        }
        val viewModel = gateway.createViewModel(preferences)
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

        val fresh = LoginSessionFixture().createViewModel(preferences)
        val restored = fresh.uiState.value
        assertClearedCredentials(restored)
        assertEquals(listOf(serverAddress, serverAddress), preferences.remembered)
    }

    @Test
    fun `server errors map to localized messages without exposing server prose`() = runTest {
        fillForm()

        assertFailure(
            invalidCredentials(),
            R.string.errors_invalidCredentialsFallback,
            "invalid username"
        )
        assertFailure(
            MarinerError.Server(429, "slow down"),
            R.string.errors_rateLimited,
            "slow down"
        )
        assertFailure(
            MarinerError.Server(500, "server busy"),
            R.string.errors_requestFailed,
            "server busy"
        )
        assertFailure(
            MarinerError.Server(403, "forbidden prose"),
            R.string.errors_requestFailed,
            "forbidden"
        )
    }

    private fun invalidCredentials() = MarinerError.Server(401, "invalid username or password")

    private fun submitAndPause(onRelease: (String, String) -> Unit): CompletableDeferred<Unit> {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        gateway.signInHandler = { server, username, _ ->
            started.complete(Unit)
            release.await()
            onRelease(server, username)
        }
        viewModel.submit()
        assertTrue(started.isCompleted)
        return release
    }

    private fun assertFieldError(@StringRes message: Int, target: LoginField) {
        val state = viewModel.uiState.value
        assertTrue(state.errorMessage == context.getString(message))
        assertEquals(target, state.failureTarget)
    }

    private fun assertNoFieldError(state: LoginUiState) {
        assertNull(state.errorMessage)
        assertNull(state.failureTarget)
    }

    private fun assertFailure(error: MarinerError, @StringRes message: Int, privateText: String) {
        gateway.signInHandler = { _, _, _ -> throw error }
        viewModel.submit()
        val state = viewModel.uiState.value
        assertTrue(state.errorMessage == context.getString(message))
        assertFalse(state.errorMessage.orEmpty().contains(privateText))
        assertNull(state.noticeMessage)
        assertFalse(state.isSubmitting)
    }

    @Test
    fun `state toString redacts a non empty password while typing submitting and failed`() =
        runTest {
            val secret = "very-secret-password"
            fillForm(password = secret)
            viewModel.uiState.value.assertRedacted(secret)

            val releaseSignIn = submitAndPause { _, _ -> throw invalidCredentials() }
            assertTrue(viewModel.uiState.value.isSubmitting)
            viewModel.uiState.value.assertRedacted(secret)

            releaseSignIn.complete(Unit)
            assertFalse(viewModel.uiState.value.isSubmitting)
            val expected = context.getString(R.string.errors_invalidCredentialsFallback)
            assertTrue(viewModel.uiState.value.errorMessage == expected)
            viewModel.uiState.value.assertRedacted(secret)
        }

    @Test
    fun `invalid server address maps to localized invalid server message`() = runTest {
        gateway.signInHandler = { address, _, _ ->
            throw MarinerError.InvalidServerAddress(address)
        }
        fillForm()

        viewModel.submit()

        assertFieldError(R.string.login_invalidServer, LoginField.Server)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `network and decoding failures map to localized errors without protocol text`() = runTest {
        fillForm()

        assertFailure(
            MarinerError.Network(ConnectException("connection refused")),
            R.string.errors_connect,
            "connection refused"
        )
        assertFailure(
            MarinerError.Network(SocketTimeoutException("read timed out")),
            R.string.errors_timeout,
            "read timed out"
        )
        assertFailure(
            MarinerError.Network(SSLHandshakeException("bad cert")),
            R.string.errors_tlsHint,
            "bad cert"
        )
        assertFailure(
            MarinerError.Decoding(IllegalArgumentException("bad json")),
            R.string.errors_requestFailed,
            "bad json"
        )
    }

    @Test
    fun `unauthorized error surfaces expiry notice instead of form error`() = runTest {
        gateway.signInHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        fillForm()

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
        gateway.signInHandler = { _, _, _ ->
            gateway.noticeState.value = SessionNotice.SessionNotSaved
            throw SessionStorageException(IOException("disk full"))
        }
        fillForm()

        viewModel.submit()

        val state = viewModel.uiState.value
        assertTrue(state.noticeMessage == context.getString(R.string.login_sessionNotSaved))
        assertNull(state.errorMessage)
        assertTrue(state.password.isEmpty())
        assertFalse(state.isSubmitting)
        state.assertRedacted("secret")
    }

    @Test
    fun `return to server clears credential errors while keeping genuine server guidance`() =
        runTest {
            gateway.signInHandler = { _, _, _ -> throw invalidCredentials() }
            fillForm()
            viewModel.submit()
            assertFieldError(R.string.errors_invalidCredentialsFallback, LoginField.Password)

            viewModel.onReturnToServer()

            val cleared = viewModel.uiState.value
            assertNoFieldError(cleared)
            assertEquals(serverAddress, cleared.serverAddress)
            assertTrue(cleared.username == "alex")
            assertTrue(cleared.password == "secret")

            viewModel.onServerAddressChange("ftp://media.example.com")
            viewModel.submit()
            assertFieldError(R.string.login_invalidServer, LoginField.Server)

            viewModel.onReturnToServer()

            assertFieldError(R.string.login_invalidServer, LoginField.Server)

            viewModel.onServerAddressChange(serverAddress)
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
        viewModel.onServerAddressChange(serverAddress)
        viewModel.submit()
        assertEquals(LoginField.Username, viewModel.uiState.value.failureTarget)

        viewModel.onReturnToServer()

        assertNoFieldError(viewModel.uiState.value)
    }

    @Test
    fun `editing any field clears transient error and notice`() = runTest {
        viewModel.submit()
        assertFieldError(R.string.login_invalidServer, LoginField.Server)

        viewModel.onServerAddressChange(serverAddress)
        assertNoFieldError(viewModel.uiState.value)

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
        invalidLoginServers.forEach { address ->
            viewModel.onServerAddressChange(address)
            assertFalse(viewModel.onContinueFromServer())
            assertFieldError(R.string.login_invalidServer, LoginField.Server)
            assertEquals(0, gateway.signInCalls)
        }

        viewModel.onServerAddressChange("media.example.com:8096")
        assertTrue(viewModel.onContinueFromServer())
        assertNoFieldError(viewModel.uiState.value)
        assertEquals(0, gateway.signInCalls)
    }

    @Test
    fun `submit rejects invalid address before missing credentials and targets server`() = runTest {
        viewModel.onServerAddressChange("ftp://media.example.com")

        viewModel.submit()

        assertFieldError(R.string.login_invalidServer, LoginField.Server)
        assertEquals(0, gateway.signInCalls)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `missing password targets password after a valid server`() = runTest {
        viewModel.onServerAddressChange(serverAddress)
        viewModel.onUsernameChange("alex")

        viewModel.submit()

        assertFieldError(R.string.login_missingFields, LoginField.Password)
        assertEquals(0, gateway.signInCalls)
    }

    @Test
    fun `dns failure targets server while wrong credentials stay at credentials`() = runTest {
        fillForm()

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(java.net.UnknownHostException("typo.example.com"))
        }
        viewModel.submit()

        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
        assertEquals(
            context.getString(R.string.errors_connect),
            viewModel.uiState.value.errorMessage
        )

        viewModel.onServerAddressChange(serverAddress)
        viewModel.onPasswordChange("secret")
        gateway.signInHandler = { _, _, _ -> throw invalidCredentials() }
        viewModel.submit()

        assertEquals(LoginField.Password, viewModel.uiState.value.failureTarget)
        assertEquals(
            context.getString(R.string.errors_invalidCredentialsFallback),
            viewModel.uiState.value.errorMessage
        )
    }

    @Test
    fun `connect and timeout failures target server for address correction`() = runTest {
        fillForm()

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
        fillForm()

        viewModel.onServerAddressChange("  https://media.example.com/  ")
        assertTrue(viewModel.uiState.value.password == "secret")

        viewModel.onServerAddressChange("https://other.example.com")
        assertTrue(viewModel.uiState.value.password.isEmpty())
        assertEquals("https://other.example.com", viewModel.uiState.value.serverAddress)
        assertTrue(viewModel.uiState.value.username == "alex")

        viewModel.onPasswordChange("other-secret")
        viewModel.onServerAddressChange("not a url")
        assertTrue(viewModel.uiState.value.password.isEmpty())
    }

    @Test
    fun `late remembered address never overwrites edits or clearing`() = runTest {
        for (address in listOf("https://typed.example.com", "")) {
            val preferences = DeferredServerAddressPreferences()
            val viewModel = gateway.createViewModel(preferences)
            viewModel.onServerAddressChange("https://temporary.example.com")
            viewModel.onServerAddressChange(address)
            preferences.result.complete("https://remembered.example.com")
            testScheduler.advanceUntilIdle()
            assertEquals(address, viewModel.uiState.value.serverAddress)
            assertNull(viewModel.uiState.value.errorMessage)
        }
    }

    @Test
    fun `late address read failure cannot replace an edited form`() = runTest {
        val preferences = DeferredServerAddressPreferences()
        val model = gateway.createViewModel(preferences)
        fillForm(model)
        val edited = model.uiState.value
        preferences.result.completeExceptionally(IOException("read failed"))
        testScheduler.advanceUntilIdle()
        assertEquals(edited, model.uiState.value)
        assertTrue(model.uiState.value.canSubmit)
        assertNull(model.uiState.value.errorMessage)
        assertEquals(0, gateway.signInCalls)
    }

    @Test
    fun `password keeps surrounding spaces and a rejected argument stays private`() = runTest {
        val password = "  spaced password  "
        gateway.signInHandler = { _, _, received ->
            assertTrue(received == password)
            throw IllegalArgumentException(received)
        }
        fillForm()
        viewModel.onPasswordChange(password)
        viewModel.submit()
        val state = viewModel.uiState.value
        assertEquals(1, gateway.signInCalls)
        assertFieldError(R.string.login_missingFields, LoginField.Password)
        state.assertRedacted(password.trim())
        assertTrue(state.canSubmit)
    }

    private fun fillForm(
        model: LoginViewModel = viewModel,
        address: String = serverAddress,
        username: String = "alex",
        password: String = "secret"
    ) {
        model.onServerAddressChange(address)
        model.onUsernameChange(username)
        model.onPasswordChange(password)
    }

    private fun assertClearedCredentials(state: LoginUiState, address: String = serverAddress) {
        assertEquals(address, state.serverAddress)
        assertTrue(state.username.isEmpty())
        assertTrue(state.password.isEmpty())
    }

    private fun assertServerOnly(state: LoginUiState, address: String = serverAddress) {
        assertClearedCredentials(state, address)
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
}

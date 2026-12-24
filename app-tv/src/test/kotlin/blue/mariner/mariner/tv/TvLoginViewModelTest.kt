package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.DeferredServerAddressPreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.core.testing.RecordingServerAddressPreferences
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.login.TvLoginField
import blue.mariner.mariner.tv.login.TvLoginFlow
import blue.mariner.mariner.tv.login.TvLoginUiState
import blue.mariner.mariner.tv.login.TvLoginViewModel
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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
class TvLoginViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createViewModel(
        gateway: FakeTvSessionGateway = FakeTvSessionGateway(initialSession = null),
        preferences: ServerAddressPreferences = InMemoryServerAddressPreferences()
    ): TvLoginViewModel = TvLoginViewModel(
        sessionGateway = gateway,
        serverAddressPreferences = preferences,
        context = context,
        errorMessages = TvErrorMessages(context)
    )

    private fun fill(viewModel: TvLoginViewModel) {
        viewModel.onServerAddressChange("https://media.example.com")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")
    }

    private fun assertServerOnly(state: TvLoginUiState) {
        assertEquals("https://media.example.com", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertNull(state.errorMessage)
        assertNull(state.errorTarget)
        assertNull(state.noticeMessage)
    }

    @Test
    fun `late remembered address never overwrites edits or clearing`() = runTest {
        for (address in listOf("https://typed.example.com", "")) {
            val preferences = DeferredServerAddressPreferences()
            val viewModel = createViewModel(preferences = preferences)
            viewModel.onServerAddressChange("https://temporary.example.com")
            viewModel.onServerAddressChange(address)
            preferences.result.complete("https://remembered.example.com")
            testScheduler.advanceUntilIdle()
            assertEquals(address, viewModel.uiState.value.serverAddress)
            assertNull(viewModel.uiState.value.errorMessage)
        }
    }

    @Test
    fun `fresh install starts empty with disabled connect`() = runTest {
        val state = createViewModel().uiState.value
        assertEquals("", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertFalse(state.isCleartextRemote)
        assertNull(state.errorMessage)
        assertNull(state.errorTarget)
    }

    @Test
    fun `remembered address is restored and remote cleartext is flagged`() = runTest {
        val viewModel = createViewModel(
            preferences = InMemoryServerAddressPreferences("  media.example.com  ")
        )
        val state = viewModel.uiState.value
        assertEquals("http://media.example.com", state.serverAddress)
        assertTrue(state.isCleartextRemote)

        viewModel.onServerAddressChange("http://localhost:8096")
        assertFalse(viewModel.uiState.value.isCleartextRemote)

        viewModel.onServerAddressChange("http://192.168.1.5:8096")
        assertTrue(viewModel.uiState.value.isCleartextRemote)

        viewModel.onServerAddressChange("https://media.example.com")
        assertFalse(viewModel.uiState.value.isCleartextRemote)
    }

    @Test
    fun `editable address stays as entered while summary and diagnostics avoid secrets`() =
        runTest {
            val viewModel = createViewModel()
            val raw = "media.example.com:7797/mount/?token=query-secret#fragment-secret"
            viewModel.onServerAddressChange(raw)
            viewModel.onUsernameChange("alex-sensitive")
            viewModel.onPasswordChange("password-secret")

            val state = viewModel.uiState.value
            assertEquals(raw, state.serverAddress)
            assertTrue(state.isCleartextRemote)
            assertEquals(
                "http://media.example.com:7797/mount",
                TvLoginFlow.displayServerAddress(state)
            )
            assertEquals(
                "http://media.example.com:7797/mount",
                TvLoginFlow.effectiveHttpWarningAddress(raw)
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
            assertNull(TvLoginFlow.displayServerAddress(invalid))
            assertNull(TvLoginFlow.effectiveHttpWarningAddress(userInfo))
        }

    @Test
    fun `remembered address read failure shows localized request error`() = runTest {
        val failing = object : ServerAddressPreferences {
            override suspend fun restore(): String? = throw IOException("broken")
            override suspend fun remember(serverAddress: String): String? = null
            override suspend fun clear() = Unit
        }
        val viewModel = createViewModel(preferences = failing)
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Server, viewModel.uiState.value.errorTarget)
    }

    @Test
    fun `continue from server validates address rules and reports invalid server`() = runTest {
        val viewModel = createViewModel()
        viewModel.onServerAddressChange("not a valid address")
        assertFalse(viewModel.continueFromServer())
        assertEquals(
            context.getString(R.string.tvLogin_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Server, viewModel.uiState.value.errorTarget)

        viewModel.onServerAddressChange("media.example.com")
        assertNull(viewModel.uiState.value.errorTarget)
        assertTrue(viewModel.continueFromServer())
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.errorTarget)
        assertTrue(viewModel.uiState.value.isCleartextRemote)

        viewModel.onServerAddressChange("ftp://media.example.com")
        assertFalse(viewModel.continueFromServer())
        assertEquals(
            context.getString(R.string.tvLogin_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Server, viewModel.uiState.value.errorTarget)
    }

    @Test
    fun `changing server address clears a previously entered password`() = runTest {
        val viewModel = createViewModel()
        fill(viewModel)
        assertEquals("secret", viewModel.uiState.value.password)

        viewModel.onServerAddressChange("https://other.example.com")
        val state = viewModel.uiState.value
        assertEquals("https://other.example.com", state.serverAddress)
        assertEquals("alex", state.username)
        assertEquals("", state.password)
        assertNull(state.errorTarget)
    }

    @Test
    fun `invalid server address does not call sign in`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val viewModel = createViewModel(gateway)
        viewModel.onServerAddressChange("not a valid address")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")

        viewModel.submit()

        assertEquals(
            context.getString(R.string.tvLogin_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Server, viewModel.uiState.value.errorTarget)
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `missing fields show validation without calling sign in`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val viewModel = createViewModel(gateway)
        viewModel.onServerAddressChange("https://media.example.com")

        viewModel.submit()

        assertEquals(
            context.getString(R.string.tvLogin_missingFields),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Username, viewModel.uiState.value.errorTarget)
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `busy sign in ignores duplicate submits and clears credentials on success`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val preferences = RecordingServerAddressPreferences()
        val gate = CompletableDeferred<Unit>()
        gateway.signInHandler = { server, username, _ ->
            preferences.remember(server)
            gate.await()
            gateway.sessionState.value = testTvSession(serverUrl = server, username = username)
        }
        val viewModel = createViewModel(gateway, preferences)
        viewModel.onServerAddressChange("  https://media.example.com  ")
        viewModel.onUsernameChange("  alex  ")
        viewModel.onPasswordChange("secret")

        viewModel.submit()
        val submitting = viewModel.uiState.value
        assertTrue(submitting.isSubmitting)
        assertEquals("  alex  ", submitting.username)
        assertEquals("secret", submitting.password)
        assertFalse(submitting.canSubmit)
        viewModel.submit()
        assertEquals(1, gateway.signInCalls.size)
        assertEquals(
            TvSignInCall("https://media.example.com", "alex", "secret"),
            gateway.signInCalls.single()
        )

        gate.complete(Unit)
        val state = viewModel.uiState.awaitTvState { !it.isSubmitting }
        assertEquals("  https://media.example.com  ", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertNull(state.errorMessage)
        assertNull(state.errorTarget)
        assertNull(state.noticeMessage)
        assertTrue(gateway.sessionState.value != null)
        assertEquals(listOf("https://media.example.com"), preferences.remembered)
    }

    @Test
    fun `same view model stays server only across sign out and session expiry`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val preferences = RecordingServerAddressPreferences()
        gateway.signInHandler = { server, username, _ ->
            preferences.remember(server)
            gateway.sessionState.value = testTvSession(
                serverUrl = server,
                username = username
            )
        }
        val viewModel = createViewModel(gateway, preferences)
        fill(viewModel)
        viewModel.submit()
        assertServerOnly(viewModel.uiState.value)

        gateway.signOut()
        assertNull(gateway.sessionState.value)
        assertServerOnly(viewModel.uiState.value)

        fill(viewModel)
        viewModel.submit()
        assertServerOnly(viewModel.uiState.value)
        gateway.handleUnauthorized()
        assertEquals(SessionNotice.SessionExpired, gateway.noticeState.value)
        assertNull(gateway.sessionState.value)
        assertServerOnly(viewModel.uiState.value)

        val fresh = createViewModel(preferences = preferences)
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
    fun `typed server network and decoding errors map to localized messages`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val viewModel = createViewModel(gateway)
        fill(viewModel)

        val serverCases = listOf(
            401 to R.string.tvErrors_invalidCredentialsFallback,
            429 to R.string.tvErrors_rateLimited,
            500 to R.string.tvErrors_requestFailed
        )
        for ((status, expected) in serverCases) {
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Server(status, "raw prose") }
            viewModel.submit()
            val state = viewModel.uiState.value
            assertEquals(context.getString(expected), state.errorMessage)
            assertEquals(TvLoginField.Password, state.errorTarget)
            assertFalse(state.errorMessage.orEmpty().contains("raw prose"))
        }

        val networkCases = listOf(
            ConnectException("refused") to R.string.tvErrors_connect,
            SocketTimeoutException("slow") to R.string.tvErrors_timeout,
            SSLHandshakeException("tls") to R.string.tvErrors_tlsHint,
            IOException("offline") to R.string.tvErrors_offline,
            IOException(
                "resolve failed",
                UnknownHostException("media.example.com")
            ) to R.string.tvErrors_connect
        )
        for ((cause, expected) in networkCases) {
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Network(cause) }
            viewModel.submit()
            val state = viewModel.uiState.value
            assertEquals(context.getString(expected), state.errorMessage)
            assertEquals(TvLoginField.Server, state.errorTarget)
        }

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.InvalidServerAddress("bad")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.tvLogin_invalidServer),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Server, viewModel.uiState.value.errorTarget)

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Decoding(IllegalArgumentException("bad body"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Password, viewModel.uiState.value.errorTarget)
    }

    @Test
    fun `wrapped DNS failure targets server and clears password when server changes`() = runTest {
        val causes = listOf(
            IOException(
                "connect failed",
                UnknownHostException("media.example.com")
            ),
            IOException(
                "connect failed",
                ConnectException("refused").apply {
                    initCause(UnknownHostException("media.example.com"))
                }
            )
        )
        for (cause in causes) {
            val gateway = FakeTvSessionGateway(initialSession = null)
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Network(cause) }
            val viewModel = createViewModel(gateway)
            fill(viewModel)

            viewModel.submit()

            val failed = viewModel.uiState.value
            assertEquals(context.getString(R.string.tvErrors_connect), failed.errorMessage)
            assertEquals(TvLoginField.Server, failed.errorTarget)
            assertEquals("secret", failed.password)

            viewModel.onServerAddressChange("https://recovered.example.com")
            val edited = viewModel.uiState.value
            assertEquals("", edited.password)
            assertNull(edited.errorMessage)
            assertNull(edited.errorTarget)
            assertTrue(viewModel.continueFromServer())

            gateway.signInHandler = { server, username, _ ->
                gateway.sessionState.value = testTvSession(
                    serverUrl = server,
                    username = username
                )
            }
            viewModel.onPasswordChange("new-secret")
            viewModel.submit()
            val recovered = viewModel.uiState.value
            assertNull(recovered.errorMessage)
            assertNull(recovered.errorTarget)
            assertEquals("", recovered.password)
            assertTrue(gateway.sessionState.value != null)
        }
    }

    @Test
    fun `credential failure keeps credentials and password for retry`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "Invalid credentials")
        }
        val viewModel = createViewModel(gateway)
        fill(viewModel)

        viewModel.submit()

        val state = viewModel.uiState.value
        assertEquals(
            context.getString(R.string.tvErrors_invalidCredentialsFallback),
            state.errorMessage
        )
        assertEquals(TvLoginField.Password, state.errorTarget)
        assertEquals("alex", state.username)
        assertEquals("secret", state.password)
        assertTrue(state.canSubmit)
        assertFalse(state.isSubmitting)
    }

    @Test
    fun `unknown host maps to connection address guidance without exposing the host`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val viewModel = createViewModel(gateway)
        fill(viewModel)
        val host = "typo.example.invalid"
        val causes = listOf(
            UnknownHostException(host),
            IOException("outer failure for $host", UnknownHostException(host))
        )
        for (cause in causes) {
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Network(cause) }
            viewModel.submit()
            val message = viewModel.uiState.value.errorMessage
            assertEquals(context.getString(R.string.tvErrors_connect), message)
            assertFalse(message.orEmpty().contains(host))
            assertFalse(message.orEmpty().contains("outer failure"))
        }
    }

    @Test
    fun `storage failure shows session not saved notice and clears password`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.signInHandler = { _, _, _ ->
            throw SessionStorageException(IOException("cannot persist"))
        }
        val viewModel = createViewModel(gateway)
        fill(viewModel)

        viewModel.submit()

        val state = viewModel.uiState.value
        assertEquals(context.getString(R.string.tvLogin_sessionNotSaved), state.noticeMessage)
        assertNull(state.errorMessage)
        assertNull(state.errorTarget)
        assertEquals("", state.password)
        assertFalse(state.isSubmitting)
    }

    @Test
    fun `unauthorized session error shows expired notice and password is redacted`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.signInHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        val viewModel = createViewModel(gateway)
        fill(viewModel)

        assertFalse(viewModel.uiState.value.toString().contains("secret"))
        assertTrue(viewModel.uiState.value.toString().contains("password=<redacted>"))

        viewModel.submit()

        assertEquals(
            context.getString(R.string.tvLogin_sessionExpired),
            viewModel.uiState.value.noticeMessage
        )
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.errorTarget)
    }

    @Test
    fun `missing credentials illegal argument maps back to validation message`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        gateway.signInHandler = { _, _, _ -> throw IllegalArgumentException("required") }
        val viewModel = createViewModel(gateway)
        fill(viewModel)

        viewModel.submit()

        assertEquals(
            context.getString(R.string.tvLogin_missingFields),
            viewModel.uiState.value.errorMessage
        )
        assertEquals(TvLoginField.Password, viewModel.uiState.value.errorTarget)
    }
}

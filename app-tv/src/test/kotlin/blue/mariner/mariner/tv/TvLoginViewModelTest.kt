package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.error.TvErrorMessages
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

    @Test
    fun `fresh install starts empty with disabled connect`() = runTest {
        val state = createViewModel().uiState.value
        assertEquals("", state.serverAddress)
        assertEquals("", state.username)
        assertEquals("", state.password)
        assertFalse(state.canSubmit)
        assertFalse(state.isCleartextRemote)
        assertNull(state.errorMessage)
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
        assertTrue(gateway.signInCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `busy sign in ignores duplicate submits and clears password on success`() = runTest {
        val gateway = FakeTvSessionGateway(initialSession = null)
        val gate = CompletableDeferred<Unit>()
        gateway.signInHandler = { server, username, _ ->
            gate.await()
            gateway.sessionState.value = testTvSession(serverUrl = server, username = username)
        }
        val viewModel = createViewModel(gateway)
        viewModel.onServerAddressChange("  https://media.example.com  ")
        viewModel.onUsernameChange("  alex  ")
        viewModel.onPasswordChange("secret")

        viewModel.submit()
        assertTrue(viewModel.uiState.value.isSubmitting)
        assertFalse(viewModel.uiState.value.canSubmit)
        viewModel.submit()
        assertEquals(1, gateway.signInCalls.size)
        assertEquals(
            TvSignInCall("https://media.example.com", "alex", "secret"),
            gateway.signInCalls.single()
        )

        gate.complete(Unit)
        val state = viewModel.uiState.awaitTvState { !it.isSubmitting }
        assertEquals("", state.password)
        assertNull(state.errorMessage)
        assertNull(state.noticeMessage)
        assertTrue(gateway.sessionState.value != null)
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
            val message = viewModel.uiState.value.errorMessage
            assertEquals(context.getString(expected), message)
            assertFalse(message.orEmpty().contains("raw prose"))
        }

        val networkCases = listOf(
            ConnectException("refused") to R.string.tvErrors_connect,
            SocketTimeoutException("slow") to R.string.tvErrors_timeout,
            SSLHandshakeException("tls") to R.string.tvErrors_tlsHint,
            IOException("offline") to R.string.tvErrors_offline
        )
        for ((cause, expected) in networkCases) {
            gateway.signInHandler = { _, _, _ -> throw MarinerError.Network(cause) }
            viewModel.submit()
            assertEquals(context.getString(expected), viewModel.uiState.value.errorMessage)
        }

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.InvalidServerAddress("bad")
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.tvLogin_invalidServer),
            viewModel.uiState.value.errorMessage
        )

        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Decoding(IllegalArgumentException("bad body"))
        }
        viewModel.submit()
        assertEquals(
            context.getString(R.string.tvErrors_requestFailed),
            viewModel.uiState.value.errorMessage
        )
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
    }
}

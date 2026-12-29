package blue.mariner.mariner.tv.login

import blue.mariner.mariner.core.api.MarinerError
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLoginFlowTest {
    @Test
    fun `fresh install starts at server entry while remembered address starts at credentials`() {
        assertEquals(TvLoginStep.Server, TvLoginFlow.initialStep(TvLoginUiState()))
        assertEquals(TvLoginField.Server, TvLoginFlow.initialStep(TvLoginUiState()).initialFocus)
        val remembered = TvLoginUiState(serverAddress = "https://media.example.com")
        assertEquals(TvLoginStep.Credentials, TvLoginFlow.initialStep(remembered))
        assertEquals(TvLoginField.Username, TvLoginFlow.initialStep(remembered).initialFocus)
        assertEquals(
            TvLoginStep.Server,
            TvLoginFlow.initialStep(TvLoginUiState(serverAddress = "not a valid address"))
        )
    }

    @Test
    fun `restored address opens credentials seamlessly unless the viewer edited server`() {
        assertEquals(
            TvLoginStep.Credentials,
            TvLoginFlow.stepAfterAddressRestored(
                current = TvLoginStep.Server,
                serverWasEdited = false,
                serverAddress = "https://media.example.com"
            )
        )
        assertEquals(
            TvLoginStep.Server,
            TvLoginFlow.stepAfterAddressRestored(
                current = TvLoginStep.Server,
                serverWasEdited = true,
                serverAddress = "https://media.example.com"
            )
        )
        assertEquals(
            TvLoginStep.Server,
            TvLoginFlow.stepAfterAddressRestored(
                current = TvLoginStep.Server,
                serverWasEdited = false,
                serverAddress = ""
            )
        )
    }

    @Test
    fun `server step continues only with an address and no submission in flight`() {
        assertFalse(TvLoginFlow.canContinueFromServer(TvLoginUiState()))
        assertFalse(TvLoginFlow.canContinueFromServer(TvLoginUiState(serverAddress = "   ")))
        assertTrue(
            TvLoginFlow.canContinueFromServer(
                TvLoginUiState(serverAddress = "https://media.example.com")
            )
        )
        assertFalse(
            TvLoginFlow.canContinueFromServer(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    isSubmitting = true
                )
            )
        )
    }

    @Test
    fun `server address validation uses shared normalization rules`() {
        assertTrue(TvLoginFlow.isValidServerAddress("https://media.example.com"))
        assertTrue(TvLoginFlow.isValidServerAddress("media.example.com/mariner"))
        assertTrue(TvLoginFlow.isValidServerAddress("http://192.168.1.5:8096"))
        assertFalse(TvLoginFlow.isValidServerAddress(""))
        assertFalse(TvLoginFlow.isValidServerAddress("   "))
        assertFalse(TvLoginFlow.isValidServerAddress("ftp://media.example.com"))
        assertFalse(TvLoginFlow.isValidServerAddress("https://user:pass@media.example.com"))
        assertFalse(TvLoginFlow.isValidServerAddress("not a valid address"))
    }

    @Test
    fun `cleartext warning reports only a safe normalized effective http address`() {
        assertEquals(
            "http://media.example.com",
            TvLoginFlow.effectiveHttpWarningAddress("media.example.com")
        )
        assertEquals(
            "http://media.example.com/base",
            TvLoginFlow.effectiveHttpWarningAddress(
                "http://media.example.com/base/?token=hidden#fragment"
            )
        )
        assertNull(TvLoginFlow.effectiveHttpWarningAddress("https://media.example.com"))
        assertNull(TvLoginFlow.effectiveHttpWarningAddress("http://localhost:8096"))
        assertNull(
            TvLoginFlow.effectiveHttpWarningAddress(
                "http://user:pass@media.example.com/base?token=hidden#fragment"
            )
        )
        assertNull(TvLoginFlow.effectiveHttpWarningAddress("not a valid address"))
    }

    @Test
    fun `credentials summary uses safe normalized address and never echoes invalid input`() {
        assertEquals(
            "https://media.example.com/mount",
            TvLoginFlow.displayServerAddress(
                TvLoginUiState(
                    serverAddress = " https://Media.Example.com/mount/?token=query-secret#fragment "
                )
            )
        )
        assertEquals(
            "http://media.example.com:7797/mount",
            TvLoginFlow.displayServerAddress(
                TvLoginUiState(
                    serverAddress = "media.example.com:7797/mount/?token=query-secret#fragment"
                )
            )
        )
        assertNull(
            TvLoginFlow.displayServerAddress(
                TvLoginUiState(
                    serverAddress = "https://user:secret@media.example.com/mount?token=hidden"
                )
            )
        )
        assertNull(TvLoginFlow.displayServerAddress(TvLoginUiState(serverAddress = "not a url")))
    }

    @Test
    fun `state diagnostics redact server address username and password`() {
        val state = TvLoginUiState(
            serverAddress = "https://user:address-secret@media.example.com/" +
                "mount?token=query-secret",
            username = "alex-sensitive",
            password = "password-secret"
        )
        val diagnostic = state.toString()
        assertEquals(false, diagnostic.contains("address-secret"))
        assertEquals(false, diagnostic.contains("query-secret"))
        assertEquals(false, diagnostic.contains("media.example.com"))
        assertEquals(false, diagnostic.contains("alex-sensitive"))
        assertEquals(false, diagnostic.contains("password-secret"))
        assertTrue(diagnostic.contains("serverAddress=<redacted>"))
        assertTrue(diagnostic.contains("username=<redacted>"))
        assertTrue(diagnostic.contains("password=<redacted>"))
    }

    @Test
    fun `changing server clears a previously entered password`() {
        assertTrue(
            TvLoginFlow.shouldClearPasswordOnServerChange(
                "https://media.example.com",
                "https://other.example.com"
            )
        )
        assertFalse(
            TvLoginFlow.shouldClearPasswordOnServerChange(
                " https://media.example.com ",
                "https://media.example.com"
            )
        )
    }

    @Test
    fun `errors focus the field that needs attention`() {
        assertNull(TvLoginFlow.errorFocusTarget(TvLoginUiState()))

        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "not a url",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Enter a valid server address"
                )
            )
        )
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Missing fields"
                )
            )
        )
        assertEquals(
            TvLoginField.Username,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    password = "secret",
                    errorMessage = "Missing fields"
                )
            )
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    errorMessage = "Missing fields"
                )
            )
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Invalid credentials"
                )
            )
        )
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Cannot connect",
                    errorTarget = TvLoginField.Server
                )
            )
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.errorFocusTarget(
                TvLoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Invalid credentials",
                    errorTarget = TvLoginField.Password
                )
            )
        )
    }

    @Test
    fun `typed failures distinguish connection and address errors from credentials`() {
        val wrappedDns = MarinerError.Network(
            IOException("resolve failed", UnknownHostException("media.example.com"))
        )
        assertEquals(TvLoginField.Server, TvLoginFlow.failureTarget(wrappedDns))
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.failureTarget(MarinerError.Network(ConnectException("refused")))
        )
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.failureTarget(MarinerError.InvalidServerAddress("bad"))
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.failureTarget(MarinerError.Server(401, "Invalid credentials"))
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.failureTarget(MarinerError.Server(500, "Server error"))
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.failureTarget(
                MarinerError.Decoding(IllegalArgumentException("bad body"))
            )
        )
        assertNull(TvLoginFlow.failureTarget(MarinerError.Unauthorized()))
    }

    @Test
    fun `validation failures target the missing or invalid field`() {
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.validationFailureTarget("ftp://media.example.com", "alex", "secret")
        )
        assertEquals(
            TvLoginField.Server,
            TvLoginFlow.validationFailureTarget("", "alex", "secret")
        )
        assertEquals(
            TvLoginField.Username,
            TvLoginFlow.validationFailureTarget("https://media.example.com", "", "secret")
        )
        assertEquals(
            TvLoginField.Password,
            TvLoginFlow.validationFailureTarget("https://media.example.com", "alex", "")
        )
    }

    @Test
    fun `back dismisses the IME before moving from credentials to server`() {
        assertEquals(
            TvLoginBackAction.DismissIme,
            TvLoginFlow.backAction(TvLoginStep.Credentials, isImeVisible = true)
        )
        assertEquals(
            TvLoginBackAction.DismissIme,
            TvLoginFlow.backAction(TvLoginStep.Server, isImeVisible = true)
        )
        assertEquals(
            TvLoginBackAction.ToServer,
            TvLoginFlow.backAction(TvLoginStep.Credentials, isImeVisible = false)
        )
        assertEquals(
            TvLoginBackAction.Exit,
            TvLoginFlow.backAction(TvLoginStep.Server, isImeVisible = false)
        )
    }
}

package blue.mariner.mariner.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginFlowTest {
    private val secureAddress = "https://media.example.com"
    private val validServer = LoginUiState(serverAddress = secureAddress)
    private val invalidScheme = LoginUiState(serverAddress = "ftp://media.example.com")

    private fun failure(target: LoginField?, message: String) =
        validServer.copy(errorMessage = message, failureTarget = target)

    private fun assertRestoredStep(
        state: LoginUiState,
        expected: LoginStep,
        serverEntryRequested: Boolean = false
    ) {
        assertEquals(expected, LoginFlow.resolvedStep(state, serverEntryRequested))
    }

    @Test
    fun `fresh install starts at server while valid remembered address starts at credentials`() {
        assertEquals(LoginStep.Server, LoginFlow.initialStep(LoginUiState()))
        assertEquals(LoginStep.Server, LoginFlow.initialStep(invalidScheme))
        assertEquals(LoginStep.Credentials, LoginFlow.initialStep(validServer))
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.initialStep(LoginUiState(serverAddress = "media.example.com"))
        )
    }

    @Test
    fun `restoration never leaves a stale credentials step without a valid address`() {
        assertRestoredStep(LoginUiState(), LoginStep.Server)
        assertRestoredStep(LoginUiState(serverAddress = "not a url"), LoginStep.Server)
        assertRestoredStep(validServer, LoginStep.Credentials)
        assertRestoredStep(validServer, LoginStep.Server, serverEntryRequested = true)
    }

    @Test
    fun `typed failure targets decide the step without inspecting message text`() {
        assertRestoredStep(failure(LoginField.Server, "anything"), LoginStep.Server)
        assertRestoredStep(failure(LoginField.Password, "anything"), LoginStep.Credentials)
        assertRestoredStep(failure(null, "Enter a valid server address"), LoginStep.Credentials)
    }

    @Test
    fun `server step continues only with a production-valid address and no submission in flight`() {
        assertFalse(LoginFlow.canContinueFromServer(LoginUiState()))
        for (address in listOf("   ") + invalidLoginServers) {
            assertFalse(LoginFlow.canContinueFromServer(LoginUiState(serverAddress = address)))
        }
        val valid = listOf(secureAddress, "media.example.com:8096", "$secureAddress/mariner/")
        for (address in valid) {
            assertTrue(LoginFlow.canContinueFromServer(LoginUiState(serverAddress = address)))
        }
        assertFalse(LoginFlow.canContinueFromServer(validServer.copy(isSubmitting = true)))
    }

    @Test
    fun `server step can still attempt an invalid nonblank address to show feedback`() {
        assertFalse(LoginFlow.canAttemptServerContinue(LoginUiState()))
        assertFalse(LoginFlow.canAttemptServerContinue(LoginUiState(serverAddress = "   ")))
        assertTrue(LoginFlow.canAttemptServerContinue(invalidScheme))
        assertFalse(LoginFlow.canAttemptServerContinue(invalidScheme.copy(isSubmitting = true)))
    }

    @Test
    fun `changing server clears a password only when the normalized server changes`() {
        fun clears(previous: String, next: String) =
            LoginFlow.shouldClearPasswordOnServerChange(previous, next)

        assertTrue(clears(secureAddress, "https://other.example.com"))
        assertTrue(clears(secureAddress, "not a url"))
        assertFalse(clears(" $secureAddress ", secureAddress))
        assertFalse(clears("$secureAddress/", secureAddress))
        assertFalse(clears("media.example.com", "http://media.example.com"))
    }

    @Test
    fun `cleartext warning address is normalized effective remote HTTP without secrets`() {
        fun warning(address: String) =
            LoginFlow.cleartextWarningAddress(LoginUiState(serverAddress = address))

        fun display(address: String) =
            LoginFlow.displayServerAddress(LoginUiState(serverAddress = address))

        val remote = "media.example.com:7797/mount/?token=secret#frag"
        assertTrue(warning(remote) == "http://media.example.com:7797/mount")
        assertTrue(warning("http://localhost:7797") == null)
        assertTrue(warning(secureAddress) == null)
        assertTrue(warning("http://user:secret@media.example.com") == null)
        val mounted = " https://Media.Example.com/mariner/?token=secret#fragment "
        assertTrue(display(mounted) == "$secureAddress/mariner")
        assertTrue(display("https://user:secret@media.example.com/mariner/?token=secret") == null)
        assertTrue(display(" not a url ") == null)
    }

    @Test
    fun `state diagnostics redact server address username and password`() {
        val state = LoginUiState(
            serverAddress = "https://user:address-secret@media.example.com/" +
                "mount?token=query-secret",
            username = "alex-sensitive",
            password = "password-secret"
        )
        state.assertRedacted(
            "address-secret",
            "query-secret",
            "media.example.com",
            "alex-sensitive",
            "password-secret"
        )
        val diagnostic = state.toString()
        for (field in listOf("serverAddress", "username", "password")) {
            assertTrue(diagnostic.contains("$field=<redacted>"))
        }
    }

    @Test
    fun `only credential targeted errors clear when returning to server`() {
        fun clears(target: LoginField?, message: String) =
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(failure(target, message))

        assertTrue(clears(LoginField.Password, "wrong credentials"))
        assertTrue(clears(LoginField.Username, "missing username"))
        assertFalse(clears(LoginField.Server, "cannot connect"))
        assertFalse(clears(null, "server guidance without typed target"))
        assertFalse(LoginFlow.shouldClearCredentialErrorOnReturnToServer(validServer))
    }

    @Test
    fun `error focus target comes from the typed state target`() {
        assertNull(LoginFlow.errorFocusTarget(LoginUiState()))
        val targeted = credentials().copy(
            errorMessage = "localized text is not parsed",
            failureTarget = LoginField.Server
        )
        assertEquals(LoginField.Server, LoginFlow.errorFocusTarget(targeted))
        val untargeted = credentials().copy(errorMessage = "Enter a valid server address")
        assertNull(LoginFlow.errorFocusTarget(untargeted))
    }
}

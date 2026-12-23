package blue.mariner.mariner.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginFlowTest {
    @Test
    fun `fresh install starts at server while valid remembered address starts at credentials`() {
        assertEquals(LoginStep.Server, LoginFlow.initialStep(LoginUiState()))
        assertEquals(
            LoginStep.Server,
            LoginFlow.initialStep(LoginUiState(serverAddress = "ftp://media.example.com"))
        )
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.initialStep(LoginUiState(serverAddress = "https://media.example.com"))
        )
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.initialStep(LoginUiState(serverAddress = "media.example.com"))
        )
    }

    @Test
    fun `restoration never leaves a stale credentials step without a valid address`() {
        assertEquals(
            LoginStep.Server,
            LoginFlow.resolvedStep(LoginUiState(), serverEntryRequested = false)
        )
        assertEquals(
            LoginStep.Server,
            LoginFlow.resolvedStep(
                LoginUiState(serverAddress = "not a url"),
                serverEntryRequested = false
            )
        )
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.resolvedStep(
                LoginUiState(serverAddress = "https://media.example.com"),
                serverEntryRequested = false
            )
        )
        assertEquals(
            LoginStep.Server,
            LoginFlow.resolvedStep(
                LoginUiState(serverAddress = "https://media.example.com"),
                serverEntryRequested = true
            )
        )
    }

    @Test
    fun `typed failure targets decide the step without inspecting message text`() {
        val validAddress = LoginUiState(serverAddress = "https://media.example.com")
        assertEquals(
            LoginStep.Server,
            LoginFlow.resolvedStep(
                validAddress.copy(
                    errorMessage = "anything",
                    failureTarget = LoginField.Server
                ),
                serverEntryRequested = false
            )
        )
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.resolvedStep(
                validAddress.copy(
                    errorMessage = "anything",
                    failureTarget = LoginField.Password
                ),
                serverEntryRequested = false
            )
        )
        assertEquals(
            LoginStep.Credentials,
            LoginFlow.resolvedStep(
                validAddress.copy(
                    errorMessage = "Enter a valid server address",
                    failureTarget = null
                ),
                serverEntryRequested = false
            )
        )
    }

    @Test
    fun `server step continues only with a production-valid address and no submission in flight`() {
        assertFalse(LoginFlow.canContinueFromServer(LoginUiState()))
        assertFalse(LoginFlow.canContinueFromServer(LoginUiState(serverAddress = "   ")))
        assertFalse(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "ftp://media.example.com")
            )
        )
        assertFalse(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "https://user:secret@media.example.com")
            )
        )
        assertFalse(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "https://")
            )
        )
        assertTrue(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "https://media.example.com")
            )
        )
        assertTrue(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "media.example.com:8096")
            )
        )
        assertTrue(
            LoginFlow.canContinueFromServer(
                LoginUiState(serverAddress = "https://media.example.com/mariner/")
            )
        )
        assertFalse(
            LoginFlow.canContinueFromServer(
                LoginUiState(
                    serverAddress = "https://media.example.com",
                    isSubmitting = true
                )
            )
        )
    }

    @Test
    fun `server step can still attempt an invalid nonblank address to show feedback`() {
        assertFalse(LoginFlow.canAttemptServerContinue(LoginUiState()))
        assertFalse(LoginFlow.canAttemptServerContinue(LoginUiState(serverAddress = "   ")))
        assertTrue(
            LoginFlow.canAttemptServerContinue(
                LoginUiState(serverAddress = "ftp://media.example.com")
            )
        )
        assertFalse(
            LoginFlow.canAttemptServerContinue(
                LoginUiState(
                    serverAddress = "ftp://media.example.com",
                    isSubmitting = true
                )
            )
        )
    }

    @Test
    fun `changing server clears a password only when the normalized server changes`() {
        assertTrue(
            LoginFlow.shouldClearPasswordOnServerChange(
                "https://media.example.com",
                "https://other.example.com"
            )
        )
        assertTrue(
            LoginFlow.shouldClearPasswordOnServerChange(
                "https://media.example.com",
                "not a url"
            )
        )
        assertFalse(
            LoginFlow.shouldClearPasswordOnServerChange(
                " https://media.example.com ",
                "https://media.example.com"
            )
        )
        assertFalse(
            LoginFlow.shouldClearPasswordOnServerChange(
                "https://media.example.com/",
                "https://media.example.com"
            )
        )
        assertFalse(
            LoginFlow.shouldClearPasswordOnServerChange(
                "media.example.com",
                "http://media.example.com"
            )
        )
    }

    @Test
    fun `cleartext warning address is normalized effective remote HTTP without secrets`() {
        assertEquals(
            "http://media.example.com:7797/mount",
            LoginFlow.cleartextWarningAddress(
                LoginUiState(serverAddress = "media.example.com:7797/mount/?token=secret#frag")
            )
        )
        assertNull(
            LoginFlow.cleartextWarningAddress(
                LoginUiState(serverAddress = "http://localhost:7797")
            )
        )
        assertNull(
            LoginFlow.cleartextWarningAddress(
                LoginUiState(serverAddress = "https://media.example.com")
            )
        )
        assertNull(
            LoginFlow.cleartextWarningAddress(
                LoginUiState(serverAddress = "http://user:secret@media.example.com")
            )
        )
        assertEquals(
            "https://media.example.com/mariner",
            LoginFlow.displayServerAddress(
                LoginUiState(
                    serverAddress = " https://Media.Example.com/mariner/?token=secret#fragment "
                )
            )
        )
        assertNull(
            LoginFlow.displayServerAddress(
                LoginUiState(
                    serverAddress = "https://user:secret@media.example.com/mariner/?token=secret"
                )
            )
        )
        assertNull(LoginFlow.displayServerAddress(LoginUiState(serverAddress = " not a url ")))
    }

    @Test
    fun `state diagnostics redact server address username and password`() {
        val state = LoginUiState(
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
    fun `only credential targeted errors clear when returning to server`() {
        val server = "https://media.example.com"
        assertTrue(
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(
                LoginUiState(
                    serverAddress = server,
                    errorMessage = "wrong credentials",
                    failureTarget = LoginField.Password
                )
            )
        )
        assertTrue(
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(
                LoginUiState(
                    serverAddress = server,
                    errorMessage = "missing username",
                    failureTarget = LoginField.Username
                )
            )
        )
        assertFalse(
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(
                LoginUiState(
                    serverAddress = server,
                    errorMessage = "cannot connect",
                    failureTarget = LoginField.Server
                )
            )
        )
        assertFalse(
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(
                LoginUiState(
                    serverAddress = server,
                    errorMessage = "server guidance without typed target"
                )
            )
        )
        assertFalse(
            LoginFlow.shouldClearCredentialErrorOnReturnToServer(
                LoginUiState(serverAddress = server)
            )
        )
    }

    @Test
    fun `error focus target comes from the typed state target`() {
        assertNull(LoginFlow.errorFocusTarget(LoginUiState()))

        val target = LoginField.Server
        assertEquals(
            target,
            LoginFlow.errorFocusTarget(
                LoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    password = "secret",
                    errorMessage = "localized text is not parsed",
                    failureTarget = target
                )
            )
        )
        assertNull(
            LoginFlow.errorFocusTarget(
                LoginUiState(
                    serverAddress = "https://media.example.com",
                    username = "alex",
                    password = "secret",
                    errorMessage = "Enter a valid server address"
                )
            )
        )
    }
}

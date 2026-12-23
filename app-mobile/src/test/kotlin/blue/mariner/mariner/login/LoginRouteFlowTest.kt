package blue.mariner.mariner.login

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.OnBackCompletedFallback
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import java.net.UnknownHostException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class LoginRouteFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `dns failure from view model returns to editable server and drops password on change`() {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(UnknownHostException("typo.example.com"))
        }
        val viewModel = LoginViewModel(
            sessionGateway = gateway,
            serverAddressPreferences = InMemoryServerAddressPreferences(
                "https://media.example.com"
            ),
            context = context,
            errorMessages = MarinerErrorMessages(context)
        )
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    LoginRoute(viewModel = viewModel)
                }
            }
        }
        composeRule.waitForIdle()
        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].performTextInput("alex")
        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(LoginField.Server, viewModel.uiState.value.failureTarget)
        assertEquals(
            context.getString(R.string.errors_connect),
            viewModel.uiState.value.errorMessage
        )
        val server = composeRule.onAllNodes(hasSetTextAction())
        server.assertCountEquals(1)
        server[0].assertIsFocused()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()

        server[0].performTextReplacement("https://media.example.org")
        composeRule.waitForIdle()
        assertEquals("https://media.example.org", viewModel.uiState.value.serverAddress)
        assertEquals("", viewModel.uiState.value.password)
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        composeRule.onNodeWithText("https://media.example.org").assertIsDisplayed()
    }

    @Test
    fun `back from remembered credentials returns to server then native back completes`() {
        val viewModel = LoginViewModel(
            sessionGateway = FakeSessionGateway(),
            serverAddressPreferences = InMemoryServerAddressPreferences(
                "https://media.example.com"
            ),
            context = context,
            errorMessages = MarinerErrorMessages(context)
        )
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    LoginRoute(viewModel = viewModel)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        assertEquals(0, owner.nativeBacks)

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, owner.nativeBacks)
    }

    @Test
    fun `back and change server clear stale credential error retry and focus server`() {
        val gateway = FakeSessionGateway()
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "invalid username or password")
        }
        val viewModel = LoginViewModel(
            sessionGateway = gateway,
            serverAddressPreferences = InMemoryServerAddressPreferences(
                "https://media.example.com"
            ),
            context = context,
            errorMessages = MarinerErrorMessages(context)
        )
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    LoginRoute(viewModel = viewModel)
                }
            }
        }
        composeRule.waitForIdle()
        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].performTextInput("alex")
        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
        assertEquals(LoginField.Password, viewModel.uiState.value.failureTarget)

        composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .performClick()
        composeRule.waitForIdle()

        val serverAfterChange = composeRule.onAllNodes(hasSetTextAction())
        serverAfterChange.assertCountEquals(1)
        serverAfterChange[0].assertIsFocused()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(error).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertDoesNotExist()
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(error).assertIsDisplayed()

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        val serverAfterBack = composeRule.onAllNodes(hasSetTextAction())
        serverAfterBack.assertCountEquals(1)
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(error).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertDoesNotExist()
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failureTarget)
        assertEquals(0, owner.nativeBacks)
    }

    private class FakeSessionGateway : SessionGateway {
        override val session: StateFlow<Session?> = MutableStateFlow(null)
        override val notice: StateFlow<SessionNotice?> = MutableStateFlow(null)
        var signInHandler: suspend (String, String, String) -> Unit = { _, _, _ -> }

        override fun authenticatedClient(): MarinerApiClient? = null

        override suspend fun restore() {}

        override suspend fun signIn(serverAddress: String, username: String, password: String) {
            signInHandler(serverAddress, username, password)
        }

        override suspend fun signOut() {}

        override suspend fun handleUnauthorized() {}

        override suspend fun applyProfile(
            profile: UserProfile,
            expectedProfileId: String
        ): Boolean = false
    }

    private class TestBackDispatcherOwner : NavigationEventDispatcherOwner {
        var nativeBacks = 0
        override val navigationEventDispatcher = NavigationEventDispatcher(
            object : OnBackCompletedFallback {
                override fun onBackCompletedFallback() {
                    nativeBacks += 1
                }
            }
        )
    }

    private class TestBackInput : NavigationEventInput() {
        fun pressBack() {
            dispatchOnBackCompleted()
        }
    }
}

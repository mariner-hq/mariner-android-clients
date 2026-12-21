package blue.mariner.mariner.login

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class LoginScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `fresh install renders branding, fields, note and disabled connect button`() {
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_server)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_password)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_selfHostedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertDoesNotExist()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(3)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[2].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `typing fills fields, shows cleartext warning and connects when complete`() {
        var state by mutableStateOf(LoginUiState())
        var connects = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = {
                        state = state.copy(
                            serverAddress = it,
                            isCleartextRemote = ServerAddress.isCleartextRemote(it)
                        )
                    },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = { connects += 1 }
                )
            }
        }

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("http://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertIsDisplayed()

        fields[1].performTextInput("alex")
        composeRule.waitForIdle()
        fields[2].performTextInput("secret")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `ime next moves focus through fields and password done submits valid form`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        var connects = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = { connects += 1 }
                )
            }
        }

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performClick()
        fields[0].performImeAction()
        composeRule.waitForIdle()
        fields[1].assertIsFocused()

        fields[1].performImeAction()
        composeRule.waitForIdle()
        fields[2].assertIsFocused()
        assertEquals(0, connects)

        fields[2].performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, connects)
    }

    @Test
    fun `password done does not submit when the form is incomplete`() {
        var state by mutableStateOf(
            LoginUiState(username = "alex", password = "secret")
        )
        var connects = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = { connects += 1 }
                )
            }
        }

        val password = composeRule.onAllNodes(hasSetTextAction())[2]
        password.performClick()
        password.performImeAction()
        composeRule.waitForIdle()

        assertEquals(0, connects)
    }

    @Test
    fun `signed out maintenance notice offers dismiss and retry actions`() {
        val notice = context.getString(R.string.common_maintenancePendingSignedOut)
        var dismisses = 0
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {},
                    maintenanceNotice = notice,
                    onDismissMaintenanceNotice = { dismisses += 1 },
                    onRetryMaintenanceNotice = { retries += 1 }
                )
            }
        }

        composeRule.onNodeWithText(notice).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismisses)
        assertEquals(1, retries)
    }

    @Test
    @Config(qualifiers = "w600dp-h1600dp", fontScale = 1.3f)
    fun `large font scale keeps login content and touch targets reachable`() {
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret"
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_selfHostedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(3)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[2].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `loading state shows connecting text and inline error and notice banners`() {
        val error = context.getString(R.string.errors_connect)
        val notice = context.getString(R.string.login_sessionExpired)
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        isSubmitting = true,
                        errorMessage = error,
                        noticeMessage = notice
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_connecting))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertDoesNotExist()
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
    }

    @Test
    fun `session notice is shown when form has no local notice`() {
        val sessionNotice = context.getString(R.string.login_sessionNotSaved)
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(),
                    sessionNotice = sessionNotice,
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(sessionNotice).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic locale renders localized resources instead of hardcoded text`() {
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(3)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[2].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onAllNodesWithText("Sign in to Mariner").assertCountEquals(0)
    }
}

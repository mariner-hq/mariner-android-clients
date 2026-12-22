package blue.mariner.mariner.tv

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
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.login.TvLoginScreen
import blue.mariner.mariner.tv.login.TvLoginUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvLoginScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `renders fields note and disabled connect with readable targets and initial focus`() {
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_tagline))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_server))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_username))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_password))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_selfHostedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertDoesNotExist()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(3)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[2].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[0].assertIsFocused()
    }

    @Test
    fun `typing shows cleartext warning and enables connect`() {
        var state by mutableStateOf(TvLoginUiState())
        var connects = 0
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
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
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()

        fields[1].performTextInput("alex")
        composeRule.waitForIdle()
        fields[2].performTextInput("secret")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `ime next moves focus and done submits valid form`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        var connects = 0
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = { connects += 1 }
                )
            }
        }

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performImeAction()
        composeRule.waitForIdle()
        fields[1].assertIsFocused()
        fields[1].performImeAction()
        composeRule.waitForIdle()
        fields[2].assertIsFocused()
        fields[2].performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, connects)
    }

    @Test
    fun `busy state shows connecting and disables connect while error is announced`() {
        val error = context.getString(R.string.tvLogin_missingFields)
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        isSubmitting = true,
                        errorMessage = error
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connecting))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(error).assertIsDisplayed()
    }

    @Test
    fun `session notice and validation error are both rendered`() {
        val error = context.getString(R.string.tvErrors_rateLimited)
        val notice = context.getString(R.string.tvLogin_sessionExpired)
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        errorMessage = error
                    ),
                    sessionNotice = notice,
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }

        composeRule.onAllNodesWithText(error).assertCountEquals(1)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
    }
}

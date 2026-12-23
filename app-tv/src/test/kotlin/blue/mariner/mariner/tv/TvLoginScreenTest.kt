package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.login.TvLoginField
import blue.mariner.mariner.tv.login.TvLoginFlow
import blue.mariner.mariner.tv.login.TvLoginScreen
import blue.mariner.mariner.tv.login.TvLoginUiState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `fresh install opens staged server entry with branding and disabled continue`() {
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

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_tagline))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_server))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_selfHostedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_username))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_password))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertDoesNotExist()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[0].assertIsFocused()
    }

    @Test
    fun `server entry advances to credentials with warning and change server`() {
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

        val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
        serverField.performTextInput("http://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("http://media.example.com")[0].assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertIsFocused()

        fields[0].performTextInput("alex")
        fields[1].performTextInput("secret")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `cleartext warning shows normalized effective address without credentials`() {
        var state by mutableStateOf(TvLoginUiState())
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
                    onConnect = {}
                )
            }
        }

        composeRule.onAllNodes(hasSetTextAction())[0]
            .performTextInput("media.example.com")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        composeRule.onNodeWithText("http://media.example.com").assertIsDisplayed()
    }

    @Test
    fun `credentials summary shows normalized address without query fragment or credentials`() {
        var state by mutableStateOf(TvLoginUiState())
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
                    onConnect = {}
                )
            }
        }

        val raw = "media.example.com:7797/mount/?token=super-secret#frag"
        val normalized = "http://media.example.com:7797/mount"
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput(raw)
        composeRule.waitForIdle()
        assertEquals(raw, state.serverAddress)

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(normalized).assertCountEquals(2)
        composeRule.onAllNodesWithText("super-secret", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("token=", substring = true).assertCountEquals(0)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    fun `invalid server address stays on server entry with inline error and focus`() {
        var state by mutableStateOf(TvLoginUiState(serverAddress = "not a valid address"))
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {},
                    onContinueFromServer = {
                        if (TvLoginFlow.isValidServerAddress(state.serverAddress)) {
                            true
                        } else {
                            state = state.copy(
                                errorMessage = context.getString(R.string.tvLogin_invalidServer)
                            )
                            false
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_invalidServer))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
    }

    @Test
    fun `async remembered server opens credentials and focuses username`() {
        var state by mutableStateOf(TvLoginUiState())
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)

        composeRule.runOnIdle {
            state = state.copy(serverAddress = "https://media.example.com")
        }
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
    }

    @Test
    fun `ime next advances from server through credentials and done submits valid form`() {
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

        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performImeAction()
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        credentials[0].performTextInput("alex")
        composeRule.waitForIdle()
        credentials[0].performImeAction()
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()
        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, connects)
    }

    @Test
    fun `physical enter and d-pad move focus through fields and primary actions`() {
        var state by mutableStateOf(TvLoginUiState(serverAddress = "https://media.example.com"))
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        credentials[0].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()
        credentials[1].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        credentials[0].assertIsFocused()
        credentials[0].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsFocused()

        credentials[0].performClick()
        composeRule.waitForIdle()
        credentials[0].performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()

        credentials[0].performTextInput("alex")
        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsFocused()
    }

    @Test
    fun `server physical enter and d-pad down advance to enabled continue`() {
        var state by mutableStateOf(TvLoginUiState())
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue)).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .performClick()
        composeRule.waitForIdle()
        val serverAgain = composeRule.onAllNodes(hasSetTextAction())[0]
        serverAgain.performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    fun `password done does not submit when the form is incomplete`() {
        var state by mutableStateOf(
            TvLoginUiState(serverAddress = "https://media.example.com", username = "alex")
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
        composeRule.waitForIdle()

        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performClick()
        password.performImeAction()
        composeRule.waitForIdle()

        assertEquals(0, connects)
    }

    @Test
    fun `remembered server opens credentials and change server clears old password`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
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
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentType,
                ContentType.Username
            )
        )
        credentials[1].assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentType,
                ContentType.Password
            )
        )

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .performClick()
        composeRule.waitForIdle()

        assertEquals("", state.password)
        val serverFields = composeRule.onAllNodes(hasSetTextAction())
        serverFields.assertCountEquals(1)
        serverFields[0].assertIsFocused()
        serverFields[0].performTextReplacement("https://other.example.com")
        composeRule.waitForIdle()
        assertEquals("https://other.example.com", state.serverAddress)
        assertEquals("alex", state.username)
        assertEquals("", state.password)

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("https://other.example.com").assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    fun `editing server address clears a previously entered password`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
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
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { state = state.copy(password = "secret") }
        composeRule.onAllNodes(hasSetTextAction())[0]
            .performTextReplacement("https://other.example.com")
        composeRule.waitForIdle()
        assertEquals("", state.password)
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
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connecting))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertDoesNotExist()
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
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText(error).assertCountEquals(1)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
    }

    @Test
    fun `credential failure keeps focus on password and uses connect as the single action`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret",
                errorMessage = context.getString(R.string.tvErrors_invalidCredentialsFallback),
                errorTarget = TvLoginField.Password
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
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvErrors_invalidCredentialsFallback))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertDoesNotExist()
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        connect.performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `connection failure returns to server entry and focuses address`() {
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        errorMessage = context.getString(R.string.tvErrors_offline),
                        errorTarget = TvLoginField.Server
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvErrors_offline))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertDoesNotExist()
    }

    @Test
    fun `connection failure recovery clears password and returns to credentials`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret",
                errorMessage = context.getString(R.string.tvErrors_connect),
                errorTarget = TvLoginField.Server
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = {
                        state = state.copy(
                            serverAddress = it,
                            errorMessage = null,
                            errorTarget = null,
                            isCleartextRemote = ServerAddress.isCleartextRemote(it)
                        )
                    },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
        serverField.assertIsFocused()
        serverField.performTextReplacement("https://other.example.com")
        composeRule.waitForIdle()

        assertEquals("https://other.example.com", state.serverAddress)
        assertEquals("alex", state.username)
        assertEquals("", state.password)
        composeRule.onNodeWithText(context.getString(R.string.tvErrors_connect))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        assertEquals("", state.password)
        assertEquals("alex", state.username)
    }

    @Test
    fun `invalid server error returns to server entry and focuses address`() {
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "not a valid address",
                        username = "alex",
                        password = "secret",
                        errorMessage = context.getString(R.string.tvLogin_invalidServer),
                        errorTarget = TvLoginField.Server
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_invalidServer))
            .assertIsDisplayed()
    }

    @Test
    fun `missing username error focuses username field`() {
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "",
                        password = "secret",
                        errorMessage = context.getString(R.string.tvLogin_missingFields),
                        errorTarget = TvLoginField.Username
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertIsFocused()
    }

    @Test
    fun `back on credentials returns to server and clears password`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                MarinerTheme {
                    TvLoginScreen(
                        state = state,
                        onServerAddressChange = { state = state.copy(serverAddress = it) },
                        onUsernameChange = { state = state.copy(username = it) },
                        onPasswordChange = { state = state.copy(password = it) },
                        onConnect = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        assertEquals("", state.password)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertIsFocused()
    }

    @Test
    fun `remote focus traversal keeps keyboard closed until center deliberately edits`() {
        var state by mutableStateOf(
            TvLoginUiState(serverAddress = "https://media.example.com")
        )
        val keyboard = RecordingKeyboardController()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MarinerTheme {
                    TvLoginScreen(
                        state = state,
                        onServerAddressChange = { state = state.copy(serverAddress = it) },
                        onUsernameChange = { state = state.copy(username = it) },
                        onPasswordChange = { state = state.copy(password = it) },
                        onConnect = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertIsFocused()
        assertEquals(0, keyboard.shows)
        assertTrue(keyboard.hides > 0)

        fields[0].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        fields[1].assertIsFocused()
        assertEquals(0, keyboard.shows)

        fields[1].performKeyInput { pressKey(Key.B) }
        composeRule.waitForIdle()
        assertTrue(
            "hardware key typing works without opening the TV keyboard",
            state.password == "b"
        )
        assertEquals(0, keyboard.shows)

        val hidesBeforeEdit = keyboard.hides
        fields[1].performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeEdit, keyboard.hides)

        fields[1].performKeyInput { pressKey(Key.A) }
        composeRule.waitForIdle()
        assertTrue("hardware key typing reaches the focused field", state.password == "ba")

        fields[1].performTextInput("lphabet")
        composeRule.waitForIdle()
        assertEquals("balphabet", state.password)
        fields[1].assertIsFocused()

        val hidesBeforeMove = keyboard.hides
        fields[1].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertTrue(keyboard.hides > hidesBeforeMove)
        assertEquals("balphabet", state.password)
    }

    @Test
    fun `ime next keeps editing on the next focused field`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "",
                password = ""
            )
        )
        val keyboard = RecordingKeyboardController()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                MarinerTheme {
                    TvLoginScreen(
                        state = state,
                        onServerAddressChange = { state = state.copy(serverAddress = it) },
                        onUsernameChange = { state = state.copy(username = it) },
                        onPasswordChange = { state = state.copy(password = it) },
                        onConnect = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        val hidesBeforeNext = keyboard.hides

        fields[0].performImeAction()
        composeRule.waitForIdle()

        fields[1].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeNext, keyboard.hides)
        fields[1].performTextInput("secret")
        composeRule.waitForIdle()
        assertEquals("secret", state.password)
    }

    @Test
    fun `focused error field draws port light ring and separate error message`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        errorMessage = error,
                        errorTarget = TvLoginField.Password
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val passwordPortLight = portLightPixels(
            pixels = pixels,
            bounds = fields[1].fetchSemanticsNode().boundsInRoot
        )
        val usernamePortLight = portLightPixels(
            pixels = pixels,
            bounds = fields[0].fetchSemanticsNode().boundsInRoot
        )
        assertTrue("focused error field ring is Port Light", passwordPortLight > 1000)
        assertTrue(passwordPortLight > usernamePortLight * 5)
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertDoesNotExist()
    }

    @Test
    fun `primary action labels are centered in TV login`() {
        var state by mutableStateOf(TvLoginUiState())
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertCenteredLabel(context.getString(R.string.tvLogin_continue))

        composeRule.runOnIdle {
            state = state.copy(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        }
        composeRule.waitForIdle()
        assertCenteredLabel(context.getString(R.string.tvLogin_connect))
    }

    @Test
    fun `living room viewport places concise brand beside bounded form`() {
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

        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.tvLogin_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.right <= formTitle.left)
        assertTrue(formTitle.width <= 480f)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text keeps fields and primary action reachable and focused`() {
        var state by mutableStateOf(TvLoginUiState())
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction())[0]
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performScrollTo().assertIsDisplayed().performTextInput("alex")
        fields[1].performScrollTo().assertIsDisplayed().performTextInput("secret")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_selfHostedNote))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic locale renders localized resources in mirrored rtl with large text`() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 1.5f)
            ) {
                MarinerTheme {
                    TvLoginScreen(
                        state = TvLoginUiState(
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
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performScrollTo().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].performScrollTo().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.tvLogin_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.left >= formTitle.right)
        composeRule.onAllNodesWithText("Sign in to Mariner").assertCountEquals(0)
        composeRule.onAllNodesWithText("Connect").assertCountEquals(0)
    }

    private fun assertCenteredLabel(label: String) {
        val button = composeRule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
        val text = composeRule.onNodeWithText(label, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "$label label center ${text.center.x} matches button ${button.center.x}",
            abs(text.center.x - button.center.x) <= 1f
        )
    }

    private fun portLightPixels(pixels: PixelMap, bounds: Rect): Int {
        val portLight = MarinerPalette.PortLight
        val left = floor(bounds.left).toInt().coerceAtLeast(0)
        val top = floor(bounds.top).toInt().coerceAtLeast(0)
        val right = ceil(bounds.right).toInt().coerceAtMost(pixels.width)
        val bottom = ceil(bounds.bottom).toInt().coerceAtMost(pixels.height)
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val color = pixels[x, y]
                if (
                    abs(color.red - portLight.red) < 0.03f &&
                    abs(color.green - portLight.green) < 0.03f &&
                    abs(color.blue - portLight.blue) < 0.03f
                ) {
                    count += 1
                }
            }
        }
        return count
    }

    private class RecordingKeyboardController : SoftwareKeyboardController {
        var shows = 0
        var hides = 0

        override fun show() {
            shows += 1
        }

        override fun hide() {
            hides += 1
        }
    }

    private class TestBackDispatcherOwner : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher()
    }

    private class TestBackInput : NavigationEventInput() {
        fun pressBack() {
            dispatchOnBackCompleted()
        }
    }
}

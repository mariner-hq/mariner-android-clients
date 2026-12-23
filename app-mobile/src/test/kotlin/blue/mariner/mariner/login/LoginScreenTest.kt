package blue.mariner.mariner.login

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.OnBackCompletedFallback
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun `fresh install opens server entry with branding and disabled continue`() {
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

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_server)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_selfHostedNote))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertDoesNotExist()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }

    @Test
    fun `server entry advances to credentials with warning and change server`() {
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

        val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
        serverField.performTextInput("http://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("http://media.example.com").assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertIsDisplayed()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertIsFocused()

        fields[0].performTextInput("alex")
        fields[1].performTextInput("secret")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `first step heading does not repeat the Mariner title`() {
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

        val brand = context.getString(R.string.app_name)
        val title = context.getString(R.string.login_title)
        assertTrue(title.isNotBlank())
        assertFalse(title.contains(brand, ignoreCase = true))
        composeRule.onNodeWithText(brand).assertIsDisplayed()
        composeRule.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun `effective remote HTTP warning shows normalized address on both steps without secrets`() {
        var state by mutableStateOf(LoginUiState())
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }

        val raw = "media.example.com:7797/mount/?token=super-secret#frag"
        val normalized = "http://media.example.com:7797/mount"
        val warning = context.getString(R.string.login_cleartextWarning)
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput(raw)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(warning).assertIsDisplayed()
        composeRule.onAllNodesWithText(normalized).assertCountEquals(1)

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(warning).assertIsDisplayed()
        composeRule.onAllNodesWithText(normalized).assertCountEquals(1)
        composeRule.onAllNodesWithText("super-secret", substring = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("token=", substring = true)
            .assertCountEquals(0)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    fun `local plain HTTP keeps the remote warning absent on both steps`() {
        var state by mutableStateOf(LoginUiState())
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }

        val warning = context.getString(R.string.login_cleartextWarning)
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("http://127.0.0.1:8096")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(warning).assertDoesNotExist()

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("http://127.0.0.1:8096").assertIsDisplayed()
        composeRule.onNodeWithText(warning).assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    fun `ime next advances from server through credentials and done submits valid form`() {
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

        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performClick()
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performImeAction()
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        credentials[0].performTextInput("alex")
        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].performImeAction()
        composeRule.waitForIdle()
        assertEquals(1, connects)
    }

    @Test
    fun `password done does not submit when the form is incomplete`() {
        var state by mutableStateOf(
            LoginUiState(serverAddress = "https://media.example.com", username = "alex")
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

        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performClick()
        password.performImeAction()
        composeRule.waitForIdle()

        assertEquals(0, connects)
    }

    @Test
    fun `remembered server opens credentials and change server clears old password`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        var passwordCallbacks = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = {
                        val serverChanged = LoginFlow.shouldClearPasswordOnServerChange(
                            state.serverAddress,
                            it
                        )
                        state = state.copy(
                            serverAddress = it,
                            password = if (serverChanged) "" else state.password,
                            isCleartextRemote = ServerAddress.isCleartextRemote(it)
                        )
                    },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = {
                        passwordCallbacks += 1
                        state = state.copy(password = it)
                    },
                    onConnect = {}
                )
            }
        }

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

        composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .performClick()
        composeRule.waitForIdle()

        val serverFields = composeRule.onAllNodes(hasSetTextAction())
        serverFields.assertCountEquals(1)
        serverFields[0].assertIsFocused()
        serverFields[0].performTextReplacement("https://other.example.com")
        composeRule.waitForIdle()
        assertEquals("https://other.example.com", state.serverAddress)
        assertEquals("alex", state.username)
        assertEquals("", state.password)
        assertEquals(0, passwordCallbacks)

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("https://other.example.com").assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp", fontScale = 1.5f)
    fun `compact large text keeps server credentials and primary action reachable`() {
        var state by mutableStateOf(LoginUiState())
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction())[0]
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_continue))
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
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.login_selfHostedNote))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp")
    fun `landscape two pane places brand beside the bounded form`() {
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

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.login_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.right <= formTitle.left)
        assertTrue(formTitle.top < brand.bottom)
    }

    @Test
    @Config(qualifiers = "w960dp-h600dp")
    fun `tablet landscape uses two panes when measured space allows`() {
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

        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.login_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.right <= formTitle.left)
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp")
    fun `tablet portrait stacks brand above a bounded form`() {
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

        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.login_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.bottom <= formTitle.top)
        assertTrue(formTitle.width < 600f)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp", fontScale = 2f)
    fun `large text in landscape falls back to one reachable column`() {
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

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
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
    fun `invalid server address shows localized error on server step without credentials`() {
        var state by mutableStateOf(LoginUiState())
        var continues = 0
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = {
                        state = state.copy(
                            serverAddress = it,
                            errorMessage = null,
                            failureTarget = null,
                            isCleartextRemote = ServerAddress.isCleartextRemote(it)
                        )
                    },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {},
                    onContinueFromServer = {
                        continues += 1
                        if (ServerAddress.normalize(state.serverAddress) == null) {
                            state = state.copy(
                                errorMessage = context.getString(R.string.login_invalidServer),
                                failureTarget = LoginField.Server
                            )
                            false
                        } else {
                            true
                        }
                    }
                )
            }
        }

        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("ftp://media.example.com")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(1, continues)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.login_invalidServer))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
    }

    @Test
    fun `connection failure returns to focused editable server and clears password on edit`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "https://media.exmple.com",
                username = "alex",
                password = "secret"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = {
                        val serverChanged = LoginFlow.shouldClearPasswordOnServerChange(
                            state.serverAddress,
                            it
                        )
                        state = state.copy(
                            serverAddress = it,
                            password = if (serverChanged) "" else state.password,
                            errorMessage = null,
                            noticeMessage = null,
                            failureTarget = null,
                            isCleartextRemote = ServerAddress.isCleartextRemote(it)
                        )
                    },
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onConnect = {}
                )
            }
        }
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle {
            state = state.copy(
                errorMessage = context.getString(R.string.errors_offline),
                failureTarget = LoginField.Server
            )
        }
        composeRule.waitForIdle()

        val server = composeRule.onAllNodes(hasSetTextAction())
        server.assertCountEquals(1)
        server[0].assertIsFocused()
        composeRule.onNodeWithText("https://media.exmple.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_offline)).assertIsDisplayed()

        server[0].performTextReplacement("https://media.example.com")
        composeRule.waitForIdle()
        assertEquals("https://media.example.com", state.serverAddress)
        assertEquals("", state.password)
    }

    @Test
    fun `system back returns from credentials to server then native back completes`() {
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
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
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()
        assertEquals(0, owner.nativeBacks)

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, owner.nativeBacks)
    }

    @Test
    fun `restoration with empty state does not restore a stale credentials step`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { state = LoginUiState() }
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.login_server)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()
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
    fun `wrong credentials error offers retry action and keeps password focus`() {
        var connects = 0
        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "alex",
                        password = "secret",
                        errorMessage = error,
                        failureTarget = LoginField.Password
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = { connects += 1 }
                )
            }
        }
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        composeRule.onNodeWithText(error)
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, connects)
    }

    @Test
    fun `invalid server error returns to server entry and focuses address`() {
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "not a valid address",
                        username = "alex",
                        password = "secret",
                        errorMessage = context.getString(R.string.login_invalidServer),
                        failureTarget = LoginField.Server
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
        composeRule.onNodeWithText(context.getString(R.string.login_invalidServer))
            .assertIsDisplayed()
    }

    @Test
    fun `missing username error focuses username field`() {
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "https://media.example.com",
                        username = "",
                        password = "secret",
                        errorMessage = context.getString(R.string.login_missingFields),
                        failureTarget = LoginField.Username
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
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic locale renders localized resources in RTL without hardcoded text`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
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
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[1].assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onAllNodesWithText("Sign in to Mariner").assertCountEquals(0)
        composeRule.onAllNodesWithText("Connect").assertCountEquals(0)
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

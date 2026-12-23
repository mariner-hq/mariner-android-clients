package blue.mariner.mariner.tv.login

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.R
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
class TvLoginImeGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var imeDp = 0f
    private var visualImeDp = 0f

    @Test
    fun `keyboard up collapses chrome and keeps server warning and continue above IME`() {
        setServerContent(serverAddress = "")
        composeRule.onAllNodes(hasSetTextAction())[0]
            .performTextInput("http://media.example.invalid")
        composeRule.waitForIdle()
        applyKeyboardInsets()

        assertChromeCollapsed()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.assertIsDisplayed()
        assertInsideSafeBounds(server.fetchSemanticsNode().boundsInRoot, "server")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "warning"
        )
        composeRule.onAllNodesWithText("http://media.example.invalid")
            .fetchSemanticsNodes()
            .forEachIndexed { index, node ->
                assertInsideSafeBounds(node.boundsInRoot, "warning address $index")
            }
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "continue"
        )
    }

    @Test
    fun `keyboard up keeps credentials summary fields and connect above IME`() {
        setCredentialsContent(serverAddress = "http://127.0.0.1:8787")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertInsideSafeBounds(
            composeRule.onNodeWithText("http://127.0.0.1:8787")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "summary address"
        )
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "change server"
        )
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "connect"
        )
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `keyboard up at 150 percent keeps credentials summary fields and connect above IME`() {
        setCredentialsContent(serverAddress = "http://127.0.0.1:8787")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertInsideSafeBounds(
            composeRule.onNodeWithText("http://127.0.0.1:8787")
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "large summary address"
        )
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "large change server"
        )
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "large username")
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "large password")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "large connect"
        )
    }

    @Test
    fun `focused field survives keyboard insets and keeps input identity and text`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "http://127.0.0.1:8787",
                username = "",
                password = ""
            )
        )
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
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performClick()
        username.assertIsFocused()
        username.performTextInput("alex")
        composeRule.waitForIdle()
        assertTrue(state.username == "alex")

        applyKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after IME")
        assertChromeCollapsed()

        clearKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after hide")
        username.performTextInput("2")
        composeRule.waitForIdle()
        assertTrue(state.username == "alex2")
        assertTrue(state.serverAddress == "http://127.0.0.1:8787")
    }

    @Test
    fun `focused password survives keyboard insets and keeps masked input identity`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "http://127.0.0.1:8787",
                username = "alex",
                password = ""
            )
        )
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
        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performClick()
        password.assertIsFocused()
        password.performTextInput("secret")
        composeRule.waitForIdle()
        assertTrue(state.password == "secret")

        applyKeyboardInsets()

        password.assertIsFocused()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "password after IME")
        assertChromeCollapsed()
        assertTrue(state.password == "secret")

        clearKeyboardInsets()

        password.assertIsFocused()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "password after hide")
        password.performTextInput("2")
        composeRule.waitForIdle()
        assertTrue(state.password == "secret2")
        assertTrue(state.username == "alex")
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic RTL keyboard up yields summary and keeps warning fields and connect above IME`() {
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            rtl = true
        )
        applyKeyboardInsets()

        assertChromeCollapsed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        val warning = composeRule
            .onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        assertAboveIme(warning.fetchSemanticsNode().boundsInRoot, "arabic warning")
        val addresses = composeRule.onAllNodesWithText("http://media.example.invalid:7797/mount")
        assertTrue(addresses.fetchSemanticsNodes().isNotEmpty())
        addresses.fetchSemanticsNodes().forEachIndexed { index, node ->
            assertAboveIme(node.boundsInRoot, "arabic warning address $index")
        }
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertAboveIme(fields[0].fetchSemanticsNode().boundsInRoot, "arabic username")
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "arabic password")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "arabic connect")

        clearKeyboardInsets()

        assertTrue(
            composeRule.onAllNodesWithText("http://media.example.invalid:7797/mount")
                .fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        fields[0].assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1920dp-h1080dp")
    fun `enlarged display keyboard up keeps focused field and continue above IME`() {
        setServerContent(serverAddress = "")
        applyKeyboardInsets(imeDp = 240f)

        assertChromeCollapsed()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.assertIsDisplayed()
        assertInsideSafeBounds(server.fetchSemanticsNode().boundsInRoot, "enlarged server")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "enlarged continue"
        )
    }

    @Test
    fun `error recovery keeps focused field error and connect clear of IME`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            errorMessage = error
        )
        applyKeyboardInsets()

        assertChromeCollapsed()
        composeRule.onNodeWithText("http://127.0.0.1:8787").assertDoesNotExist()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveIme(fields[0].fetchSemanticsNode().boundsInRoot, "error username")
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "error password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveIme(message.fetchSemanticsNode().boundsInRoot, "error message")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "error connect")

        clearKeyboardInsets()

        fields[1].assertIsFocused()
        composeRule.onNodeWithText("http://127.0.0.1:8787").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        connect.assertIsDisplayed()
    }

    @Test
    fun `zero reported IME inset yields error summary and keeps connect above keyboard`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            errorMessage = error
        )
        applyKeyboardInsets(imeDp = 0f, imeVisible = true, visualImeDp = 240f)

        composeRule.onNodeWithText("http://127.0.0.1:8787").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveVisualIme(fields[0].fetchSemanticsNode().boundsInRoot, "mismatch username")
        assertAboveVisualIme(fields[1].fetchSemanticsNode().boundsInRoot, "mismatch password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveVisualIme(message.fetchSemanticsNode().boundsInRoot, "mismatch error")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveVisualIme(connect.fetchSemanticsNode().boundsInRoot, "mismatch connect")

        clearKeyboardInsets()

        fields[1].assertIsFocused()
        composeRule.onNodeWithText("http://127.0.0.1:8787").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        connect.assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text zero IME inset yields error summary and keeps connect above keyboard`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            errorMessage = error
        )
        applyKeyboardInsets(imeDp = 0f, imeVisible = true, visualImeDp = 240f)

        composeRule.onNodeWithText("http://127.0.0.1:8787").assertDoesNotExist()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveVisualIme(message.fetchSemanticsNode().boundsInRoot, "large mismatch error")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveVisualIme(connect.fetchSemanticsNode().boundsInRoot, "large mismatch connect")
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic RTL zero IME inset yields error summary and keeps connect above keyboard`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            rtl = true,
            errorMessage = error
        )
        applyKeyboardInsets(imeDp = 0f, imeVisible = true, visualImeDp = 240f)

        composeRule.onNodeWithText("http://127.0.0.1:8787").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveVisualIme(message.fetchSemanticsNode().boundsInRoot, "arabic mismatch error")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveVisualIme(connect.fetchSemanticsNode().boundsInRoot, "arabic mismatch connect")
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic RTL error recovery keeps focused password error and connect above IME`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            rtl = true,
            errorMessage = error
        )
        applyKeyboardInsets()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "arabic error password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveIme(message.fetchSemanticsNode().boundsInRoot, "arabic error message")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "arabic error connect")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text error recovery keeps focused password error and connect above IME`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://127.0.0.1:8787",
            errorMessage = error
        )
        applyKeyboardInsets()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "large error password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveIme(message.fetchSemanticsNode().boundsInRoot, "large error message")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "large error connect")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text remote warning error keeps focused password and connect above IME`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            errorMessage = error
        )
        applyKeyboardInsets()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveIme(fields[0].fetchSemanticsNode().boundsInRoot, "large warning username")
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "large warning password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveIme(message.fetchSemanticsNode().boundsInRoot, "large warning error")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "large warning connect")
    }

    @Test
    fun `remote cleartext warning and credentials stay above IME with comfortable margin`() {
        setCredentialsContent(serverAddress = "http://media.example.invalid")
        applyKeyboardInsets()

        assertChromeCollapsed()
        val warning = composeRule
            .onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        assertAboveIme(warning.fetchSemanticsNode().boundsInRoot, "credentials warning")
        composeRule.onAllNodesWithText("http://media.example.invalid")
            .fetchSemanticsNodes()
            .forEachIndexed { index, node ->
                assertAboveIme(node.boundsInRoot, "credentials warning address $index")
            }
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertAboveIme(fields[0].fetchSemanticsNode().boundsInRoot, "warning username")
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "warning password")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "warning connect")
    }

    @Test
    fun `remote warning with error scrolls to keep focused field error and connect above IME`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://media.example.invalid",
            errorMessage = error
        )
        applyKeyboardInsets()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "warning error password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        assertAboveIme(message.fetchSemanticsNode().boundsInRoot, "warning error message")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "warning error connect")
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertExists()
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp")
    fun `short focused server stays fully visible when IME opens resizes and advances`() {
        val error = context.getString(R.string.tvErrors_offline)
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(
                        serverAddress = "http://media.example.invalid:7797/mount",
                        username = "alex",
                        password = "secret",
                        errorMessage = error,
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
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.assertIsFocused()
        val fullHeight = server.fetchSemanticsNode().boundsInRoot.height

        applyKeyboardInsets(imeDp = 180f)
        assertFieldFullyVisible(server, "focused server at 180dp IME", fullHeight)

        applyKeyboardInsets(imeDp = 220f)
        assertFieldFullyVisible(server, "focused server at 220dp IME", fullHeight)

        applyKeyboardInsets(imeDp = 140f)
        assertFieldFullyVisible(server, "focused server at 140dp IME", fullHeight)

        server.performImeAction()
        composeRule.waitForIdle()
        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        assertFieldFullyVisible(credentials[0], "username after Next from server")
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp")
    fun `short focused username and password stay fully visible through IME next and return`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            errorMessage = error
        )
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performClick()
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        val usernameHeight = fields[0].fetchSemanticsNode().boundsInRoot.height
        val passwordHeight = fields[1].fetchSemanticsNode().boundsInRoot.height

        applyKeyboardInsets(imeDp = 180f)
        assertFieldFullyVisible(fields[0], "focused username at 180dp IME", usernameHeight)

        applyKeyboardInsets(imeDp = 220f)
        assertFieldFullyVisible(fields[0], "focused username at 220dp IME", usernameHeight)

        fields[0].performImeAction()
        composeRule.waitForIdle()
        fields[1].assertIsFocused()
        assertFieldFullyVisible(fields[1], "password after Next", passwordHeight)

        applyKeyboardInsets(imeDp = 140f)
        assertFieldFullyVisible(fields[1], "password after IME resize", passwordHeight)

        fields[1].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        assertFieldFullyVisible(fields[0], "username after returning from password", usernameHeight)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp", fontScale = 1.5f)
    fun `short large text focused username stays fully visible while actions scroll`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            errorMessage = error
        )
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performClick()
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        val usernameHeight = fields[0].fetchSemanticsNode().boundsInRoot.height
        val passwordHeight = fields[1].fetchSemanticsNode().boundsInRoot.height

        applyKeyboardInsets(imeDp = 180f)
        assertFieldFullyVisible(fields[0], "large focused username", usernameHeight)

        fields[0].performImeAction()
        composeRule.waitForIdle()
        fields[1].assertIsFocused()
        assertFieldFullyVisible(fields[1], "large password after Next", passwordHeight)

        fields[1].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        assertFieldFullyVisible(fields[0], "large username after return", usernameHeight)

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
    }

    @Test
    fun `ime next from server keeps editing through username and done submits`() {
        var state by mutableStateOf(TvLoginUiState())
        var connects = 0
        val keyboard = RecordingKeyboardController()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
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
        }
        composeRule.waitForIdle()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        applyKeyboardInsets()
        assertEquals(1, keyboard.shows)
        val hidesBeforeNext = keyboard.hides

        server.performImeAction()
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeNext, keyboard.hides)

        credentials[0].performTextInput("alex")
        composeRule.waitForIdle()
        credentials[0].performImeAction()
        composeRule.waitForIdle()

        credentials[1].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeNext, keyboard.hides)

        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].performImeAction()
        composeRule.waitForIdle()

        assertEquals(1, connects)
        assertEquals(1, keyboard.shows)
        assertTrue(keyboard.hides > hidesBeforeNext)
    }

    @Test
    fun `hardware enter while editing keeps keyboard and submits from password`() {
        var state by mutableStateOf(TvLoginUiState())
        var connects = 0
        val keyboard = RecordingKeyboardController()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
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
        }
        composeRule.waitForIdle()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        applyKeyboardInsets()
        assertEquals(1, keyboard.shows)
        val hidesBeforeEnter = keyboard.hides

        server.performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        assertEquals(hidesBeforeEnter, keyboard.hides)

        credentials[0].performTextInput("alex")
        composeRule.waitForIdle()
        credentials[0].performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        credentials[1].assertIsFocused()
        assertEquals(hidesBeforeEnter, keyboard.hides)

        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        assertEquals(1, connects)
        assertEquals(1, keyboard.shows)
        assertTrue(keyboard.hides > hidesBeforeEnter)
    }

    @Test
    fun `remote continue with keyboard closed advances without opening keyboard`() {
        var state by mutableStateOf(TvLoginUiState())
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
        composeRule.onAllNodes(hasSetTextAction())[0]
            .performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        assertEquals(0, keyboard.shows)

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()

        val credentials = composeRule.onAllNodes(hasSetTextAction())
        credentials.assertCountEquals(2)
        credentials[0].assertIsFocused()
        assertEquals(0, keyboard.shows)

        credentials[0].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()
        assertEquals(0, keyboard.shows)
    }

    @Test
    fun `incomplete password done keeps editing without closing keyboard`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = ""
            )
        )
        var connects = 0
        val keyboard = RecordingKeyboardController()
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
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
        }
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        val password = fields[1]
        password.assertIsFocused()
        password.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        applyKeyboardInsets()
        val hidesBeforeDone = keyboard.hides

        password.performImeAction()
        composeRule.waitForIdle()

        assertEquals(0, connects)
        password.assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeDone, keyboard.hides)
    }

    @Test
    fun `back dismisses active editing while preserving credentials and input`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        val keyboard = RecordingKeyboardController()
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner,
                LocalSoftwareKeyboardController provides keyboard
            ) {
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
        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        applyKeyboardInsets()
        password.performTextInput("x")
        composeRule.waitForIdle()
        assertEquals("secretx", state.password)
        val hidesBeforeBack = keyboard.hides

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        assertTrue(keyboard.hides > hidesBeforeBack)
        assertEquals("secretx", state.password)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
        password.assertIsFocused()

        clearKeyboardInsets()
        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        assertEquals("", state.password)
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
        assertEquals(1, keyboard.shows)
    }

    @Test
    fun `back dismisses IME before navigating from credentials`() {
        var state by mutableStateOf(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = "secret"
            )
        )
        val keyboard = RecordingKeyboardController()
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner,
                LocalSoftwareKeyboardController provides keyboard
            ) {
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
        applyKeyboardInsets()
        val hidesBeforeBack = keyboard.hides

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        assertTrue(keyboard.hides > hidesBeforeBack)
        assertTrue(state.password == "secret")
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()

        clearKeyboardInsets()
        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()

        assertTrue(state.password.isEmpty())
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
    }

    private fun setServerContent(serverAddress: String) {
        var state by mutableStateOf(TvLoginUiState(serverAddress = serverAddress))
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = state,
                    onServerAddressChange = { state = state.copy(serverAddress = it) },
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
    }

    private fun setCredentialsContent(
        serverAddress: String,
        rtl: Boolean = false,
        errorMessage: String? = null
    ) {
        composeRule.setContent {
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MarinerTheme {
                    TvLoginScreen(
                        state = TvLoginUiState(
                            serverAddress = serverAddress,
                            username = "alex",
                            password = "secret",
                            errorMessage = errorMessage,
                            errorTarget = if (errorMessage != null) TvLoginField.Password else null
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
    }

    private fun applyKeyboardInsets(
        imeDp: Float = 240f,
        imeVisible: Boolean = imeDp > 0f,
        visualImeDp: Float = imeDp
    ) {
        this.imeDp = imeDp
        this.visualImeDp = visualImeDp
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val density = activity.resources.displayMetrics.density
        val ime = (imeDp * density).toInt()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 0, 0, 0))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
            .setVisible(WindowInsets.Type.statusBars(), false)
            .setVisible(WindowInsets.Type.navigationBars(), false)
            .setVisible(WindowInsets.Type.ime(), imeVisible)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }

    private fun clearKeyboardInsets() {
        applyKeyboardInsets(imeDp = 0f)
        imeDp = 0f
        visualImeDp = 0f
    }

    private fun assertAboveVisualIme(bounds: Rect, label: String) {
        val density = composeRule.activity.resources.displayMetrics.density
        val root = rootBounds()
        val visualTop = root.bottom - visualImeDp * density
        assertTrue(
            "$label top ${bounds.top} inside screen",
            bounds.top >= root.top - 0.5f
        )
        assertTrue(
            "$label bottom ${bounds.bottom} leaves a positive gap above visual keyboard $visualTop",
            bounds.bottom < visualTop - 0.5f
        )
        assertTrue("$label left ${bounds.left} inside screen", bounds.left >= 0f)
        assertTrue(
            "$label right ${bounds.right} inside screen ${root.right}",
            bounds.right <= root.right + 0.5f
        )
    }

    private fun assertChromeCollapsed() {
        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_selfHostedNote))
            .assertDoesNotExist()
    }

    private fun scrollContainer() = composeRule.onNode(
        hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    )

    private fun assertInsideSafeBounds(bounds: Rect, label: String) {
        val density = composeRule.activity.resources.displayMetrics.density
        val root = rootBounds()
        val bottomLimit = if (imeDp > 0f) {
            root.bottom - imeDp * density
        } else {
            root.bottom
        }
        assertTrue(
            "$label top ${bounds.top} inside screen",
            bounds.top >= root.top - 0.5f
        )
        assertTrue(
            "$label bottom ${bounds.bottom} above safe bottom $bottomLimit",
            bounds.bottom <= bottomLimit + 0.5f
        )
        assertTrue("$label left ${bounds.left} inside screen", bounds.left >= 0f)
        assertTrue(
            "$label right ${bounds.right} inside screen ${root.right}",
            bounds.right <= root.right + 0.5f
        )
    }

    private fun assertFieldFullyVisible(
        node: SemanticsNodeInteraction,
        label: String,
        fullHeight: Float? = null
    ) {
        val bounds = node.assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        assertAboveIme(bounds, label)
        if (fullHeight != null) {
            assertTrue(
                "$label unclipped height ${bounds.height} matches $fullHeight",
                kotlin.math.abs(bounds.height - fullHeight) <= 0.5f
            )
        }
    }

    private fun assertAboveIme(bounds: Rect, label: String, margin: Dp = MarinerSpacing.md) {
        val density = composeRule.activity.resources.displayMetrics.density
        val root = rootBounds()
        val marginPx = margin.value * density
        val safeBottom = if (imeDp > 0f) {
            root.bottom - imeDp * density
        } else {
            root.bottom
        }
        assertTrue(
            "$label top ${bounds.top} inside screen",
            bounds.top >= root.top - 0.5f
        )
        assertTrue(
            "$label bottom ${bounds.bottom} at least ${margin.value}dp above safe bottom " +
                "$safeBottom (marginPx $marginPx)",
            bounds.bottom <= safeBottom - marginPx + 0.5f
        )
        assertTrue("$label left ${bounds.left} inside screen", bounds.left >= 0f)
        assertTrue(
            "$label right ${bounds.right} inside screen ${root.right}",
            bounds.right <= root.right + 0.5f
        )
    }

    private fun rootBounds(): Rect = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        .maxBy { it.boundsInRoot.width * it.boundsInRoot.height }
        .boundsInRoot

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

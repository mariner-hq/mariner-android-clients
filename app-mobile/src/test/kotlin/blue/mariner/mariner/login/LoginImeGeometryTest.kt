package blue.mariner.mariner.login

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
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
@Config(qualifiers = "w360dp-h640dp")
class LoginImeGeometryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var statusBarDp = 24f
    private var imeDp = 0f
    private var navigationBarDp = 0f

    @Test
    fun `keyboard up collapses brand heading and keeps credentials above IME at 360x640`() {
        setCredentialsContent(serverAddress = "https://media.example.com")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertScrollClippedToSafeBounds()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.login_connect))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "connect"
        )
    }

    @Test
    fun `keyboard up keeps remote HTTP warning credentials and submit above IME at 360x640`() {
        setCredentialsContent(serverAddress = "http://media.example.com")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "warning"
        )
        val addresses = composeRule.onAllNodesWithText("http://media.example.com")
        addresses.assertCountEquals(1)
        assertInsideSafeBounds(addresses[0].fetchSemanticsNode().boundsInRoot, "summary address")
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.login_connect))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "connect"
        )
    }

    @Test
    fun `keyboard up on server step keeps server field and continue above IME at 360x640`() {
        setServerContent()
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertScrollClippedToSafeBounds()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.assertIsDisplayed()
        assertInsideSafeBounds(server.fetchSemanticsNode().boundsInRoot, "server")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.login_continue))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "continue"
        )
    }

    @Test
    fun `focused username keeps label and field inside safe bounds when IME opens`() {
        setCredentialsContent(serverAddress = "http://127.0.0.1:8096")
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performClick()
        username.assertIsFocused()

        applyKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "focused username")
        val label = composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertIsDisplayed()
        assertInsideSafeBounds(label.fetchSemanticsNode().boundsInRoot, "username label")
        assertScrollClippedToSafeBounds()
    }

    @Test
    fun `focused field survives insets changes and keeps typed text`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "http://127.0.0.1:8096",
                username = "",
                password = ""
            )
        )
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
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performClick()
        username.performTextInput("alex")
        composeRule.waitForIdle()
        assertEquals("alex", state.username)

        applyKeyboardInsets(statusBarDp = 24, imeDp = 280)

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after IME")

        applySystemInsets(statusBarDp = 24, imeDp = 0, navigationBarDp = 24)

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after hide")
        username.performTextInput("2")
        composeRule.waitForIdle()
        assertEquals("alex2", state.username)
        assertEquals("http://127.0.0.1:8096", state.serverAddress)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp")
    fun `landscape keyboard opening preserves focused server field and composition`() {
        setServerContent()
        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performClick()
        server.assertIsFocused()

        applySystemInsets(statusBarDp = 24, imeDp = 200)

        server.assertIsFocused()
        assertChromeCollapsed()
        assertInsideSafeBounds(server.fetchSemanticsNode().boundsInRoot, "landscape server")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.login_continue))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "landscape continue"
        )
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp")
    fun `landscape keyboard opening preserves focused credentials field across layout switch`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "http://media.example.invalid:7797/mount",
                username = "",
                password = ""
            )
        )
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
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performScrollTo().performClick()
        username.assertIsFocused()
        username.performTextInput("alex")
        composeRule.waitForIdle()
        assertEquals("alex", state.username)

        applySystemInsets(statusBarDp = 24, imeDp = 180)

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "landscape username")
        assertChromeCollapsed()
        composeRule.onAllNodesWithText("http://media.example.invalid:7797/mount")
            .assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.5f)
    fun `keyboard up large text scrolls to submit inside safe bounds`() {
        setCredentialsContent(serverAddress = "https://media.example.com")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertScrollClippedToSafeBounds()
        val scroll = scrollContainer().fetchSemanticsNode()
        val range = scroll.config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("large text should overflow the keyboard viewport", range.maxValue() > 0f)

        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "password")
        val connect = composeRule.onNodeWithText(context.getString(R.string.login_connect))
        connect.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(connect.fetchSemanticsNode().boundsInRoot, "connect")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.5f)
    fun `large text without keyboard scrolls naturally at 360x640`() {
        setCredentialsContent(serverAddress = "https://media.example.com")
        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        val connect = composeRule.onNodeWithText(context.getString(R.string.login_connect))
        connect.performScrollTo().assertIsDisplayed()
        val root = rootBounds()
        assertTrue(
            "connect stays inside the viewport",
            connect.fetchSemanticsNode().boundsInRoot.bottom <= root.bottom + 0.5f
        )
    }

    @Test
    fun `compact HTTP credentials stack change server keep warning and show Connect`() {
        setCredentialsContent(serverAddress = "media.example.invalid:7797/mount")
        applySystemInsets(statusBarDp = 24, imeDp = 0, navigationBarDp = 24)
        val normalized = "http://media.example.invalid:7797/mount"

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertIsDisplayed()
        val addresses = composeRule.onAllNodesWithText(normalized)
        addresses.assertCountEquals(1)
        val address = addresses[0].fetchSemanticsNode().boundsInRoot
        assertInsideSafeBounds(address, "normalized address")
        val change = composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "change server sits below the address on compact widths",
            change.top >= address.bottom - 0.5f
        )
        assertInsideSafeBounds(change, "change server")
        val connect = composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertInsideSafeBounds(connect, "connect")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun `200 percent credentials keep long URL readable and fields reachable`() {
        setCredentialsContent(serverAddress = "media.example.invalid:7797/mount")
        applySystemInsets(statusBarDp = 24, imeDp = 0, navigationBarDp = 24)
        val normalized = "http://media.example.invalid:7797/mount"
        val density = composeRule.activity.resources.displayMetrics.density

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertDoesNotExist()
        val label = composeRule.onNodeWithText(context.getString(R.string.login_server))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "server summary label stays on one line at 200 percent",
            label.height < 48f * density
        )
        val addresses = composeRule.onAllNodesWithText(normalized)
        addresses.assertCountEquals(1)
        val address = addresses[0].assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertInsideSafeBounds(address, "long normalized address")
        val change = composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "change server stacks below the long address at 200 percent",
            change.top >= address.bottom - 0.5f
        )
        composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .performScrollTo()
            .assertIsDisplayed()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "200 percent username")
        fields[1].performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "200 percent password")
        val connect = composeRule.onNodeWithText(context.getString(R.string.login_connect))
        connect.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(connect.fetchSemanticsNode().boundsInRoot, "200 percent connect")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun `200 percent focused fields and labels stay inside safe bounds with IME`() {
        setCredentialsContent(serverAddress = "media.example.invalid:7797/mount")
        val fields = composeRule.onAllNodes(hasSetTextAction())
        val password = fields[1]
        password.performScrollTo().performClick()
        password.assertIsFocused()
        applyKeyboardInsets()

        password.assertIsFocused()
        assertInsideSafeBounds(
            password.fetchSemanticsNode().boundsInRoot,
            "200 percent ime password"
        )
        val passwordLabel = composeRule.onNodeWithText(context.getString(R.string.login_password))
            .assertIsDisplayed()
        assertInsideSafeBounds(
            passwordLabel.fetchSemanticsNode().boundsInRoot,
            "200 percent ime password label"
        )
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performScrollTo().performClick()
        username.assertIsFocused()
        assertInsideSafeBounds(
            username.fetchSemanticsNode().boundsInRoot,
            "200 percent ime username"
        )
        val usernameLabel = composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertIsDisplayed()
        assertInsideSafeBounds(
            usernameLabel.fetchSemanticsNode().boundsInRoot,
            "200 percent ime username label"
        )
    }

    @Test
    fun `error feedback and retry action stay inside safe bounds with IME`() {
        setErrorContent()
        applyKeyboardInsets()
        composeRule.waitForIdle()

        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.assertIsFocused()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "error password")
        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        val message = composeRule.onNodeWithText(error)
        message.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(message.fetchSemanticsNode().boundsInRoot, "error message")
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
        retry.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(retry.fetchSemanticsNode().boundsInRoot, "try again")
    }

    @Test
    fun `error card stays above navigation bar when clean`() {
        setErrorContent()
        applySystemInsets(statusBarDp = 24, imeDp = 0, navigationBarDp = 24)

        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        val message = composeRule.onNodeWithText(error)
        message.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(message.fetchSemanticsNode().boundsInRoot, "clean error message")
        val retry = composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
        retry.performScrollTo().assertIsDisplayed()
        assertInsideSafeBounds(retry.fetchSemanticsNode().boundsInRoot, "clean try again")
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp")
    fun `arabic RTL focused field and summary stay inside safe bounds with IME`() {
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            rtl = true
        )
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performClick()
        username.assertIsFocused()
        applyKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "arabic username")
        val label = composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertIsDisplayed()
        assertInsideSafeBounds(label.fetchSemanticsNode().boundsInRoot, "arabic username label")
        val warning = composeRule.onNodeWithText(context.getString(R.string.login_cleartextWarning))
            .assertIsDisplayed()
        assertInsideSafeBounds(warning.fetchSemanticsNode().boundsInRoot, "arabic warning")
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp")
    fun `arabic compact summary stacks change server and keeps full address in RTL bounds`() {
        setCredentialsContent(
            serverAddress = "media.example.invalid:7797/mount",
            rtl = true
        )
        applySystemInsets(statusBarDp = 24, imeDp = 0, navigationBarDp = 24)
        val normalized = "http://media.example.invalid:7797/mount"

        val addresses = composeRule.onAllNodesWithText(normalized)
        addresses.assertCountEquals(1)
        val address = addresses[0].assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertInsideSafeBounds(address, "arabic normalized address")
        val change = composeRule.onNodeWithText(context.getString(R.string.login_changeServer))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "arabic change server sits below the address",
            change.top >= address.bottom - 0.5f
        )
        assertInsideSafeBounds(change, "arabic change server")
        val connect = composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertInsideSafeBounds(connect, "arabic connect")
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `landscape 97dp usable viewport keeps focused fields and labels inside`() {
        var state by mutableStateOf(
            LoginUiState(
                serverAddress = "http://127.0.0.1:8098",
                username = "",
                password = ""
            )
        )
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
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performScrollTo().performClick()
        username.assertIsFocused()

        val density = composeRule.activity.resources.displayMetrics.density
        val statusBarDp = 24
        val finalImeDp = 239
        for (imeDp in listOf(48, 96, 144, 192, finalImeDp)) {
            applySystemInsets(statusBarDp = statusBarDp, imeDp = imeDp, navigationBarDp = 0)
            composeRule.waitForIdle()
            username.assertIsFocused()
            assertFieldAndLabelInsideSafeBounds(username, R.string.login_username, "username")
        }
        assertEquals(
            "real phone geometry leaves 97dp between status bar and IME",
            97f * density,
            safeBottomPx() - statusBarDp * density,
            0.5f
        )

        var typed = ""
        for (character in "alex") {
            typed += character
            username.performTextInput(character.toString())
            composeRule.waitForIdle()
            assertEquals(typed, state.username)
            username.assertIsFocused()
            assertFieldAndLabelInsideSafeBounds(username, R.string.login_username, "typed username")
        }

        username.performImeAction()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[1].assertIsFocused()
        assertEquals("alex", state.username)
        assertFieldAndLabelInsideSafeBounds(fields[1], R.string.login_password, "password")

        var password = ""
        for (character in "secret") {
            password += character
            fields[1].performTextInput(character.toString())
            composeRule.waitForIdle()
            assertEquals(password, state.password)
            fields[1].assertIsFocused()
            assertFieldAndLabelInsideSafeBounds(
                fields[1],
                R.string.login_password,
                "typed password"
            )
        }
        assertEquals("alex", state.username)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `landscape short 70dp usable viewport still fits focused field and label`() {
        setCredentialsContent(serverAddress = "http://127.0.0.1:8098")
        val username = composeRule.onAllNodes(hasSetTextAction())[0]
        username.performScrollTo().performClick()
        username.assertIsFocused()
        applySystemInsets(statusBarDp = 24, imeDp = 266, navigationBarDp = 0)
        composeRule.waitForIdle()

        username.assertIsFocused()
        assertFieldAndLabelInsideSafeBounds(username, R.string.login_username, "short username")
        val density = composeRule.activity.resources.displayMetrics.density
        assertEquals(70f * density, safeBottomPx() - 24f * density, 0.5f)
    }

    private fun assertFieldAndLabelInsideSafeBounds(
        field: SemanticsNodeInteraction,
        labelRes: Int,
        name: String
    ) {
        val bounds = field.fetchSemanticsNode().boundsInRoot
        assertTrue("$name field has visible size", bounds.width > 0f && bounds.height > 0f)
        assertInsideSafeBounds(bounds, "$name field")
        val label = composeRule.onNodeWithText(
            context.getString(labelRes),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val labelBounds = label.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "$name label has visible size",
            labelBounds.width > 0f && labelBounds.height > 0f
        )
        assertInsideSafeBounds(labelBounds, "$name label")
        assertTrue(
            "$name label stays within its field",
            labelBounds.top >= bounds.top - 0.5f && labelBounds.bottom <= bounds.bottom + 0.5f
        )
    }

    private fun setServerContent() {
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
    }

    private fun setCredentialsContent(serverAddress: String, rtl: Boolean = false) {
        composeRule.setContent {
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MarinerTheme {
                    LoginScreen(
                        state = LoginUiState(
                            serverAddress = serverAddress,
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
    }

    private fun setErrorContent() {
        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        composeRule.setContent {
            MarinerTheme {
                LoginScreen(
                    state = LoginUiState(
                        serverAddress = "http://127.0.0.1:8096",
                        username = "alex",
                        password = "secret",
                        errorMessage = error,
                        failureTarget = LoginField.Password
                    ),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun applyKeyboardInsets(statusBarDp: Int = 24, imeDp: Int = 280) {
        applySystemInsets(statusBarDp = statusBarDp, imeDp = imeDp, navigationBarDp = 0)
    }

    private fun applySystemInsets(statusBarDp: Int = 24, imeDp: Int = 0, navigationBarDp: Int = 0) {
        this.statusBarDp = statusBarDp.toFloat()
        this.imeDp = imeDp.toFloat()
        this.navigationBarDp = navigationBarDp.toFloat()
        val activity = composeRule.activity
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val density = activity.resources.displayMetrics.density
        val status = (statusBarDp * density).toInt()
        val ime = (imeDp * density).toInt()
        val navigation = (navigationBarDp * density).toInt()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, status, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, status, 0, navigation))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
            .setVisible(WindowInsets.Type.statusBars(), true)
            .setVisible(WindowInsets.Type.navigationBars(), navigationBarDp > 0)
            .setVisible(WindowInsets.Type.ime(), imeDp > 0)
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        composeRule.waitForIdle()
    }

    private fun assertChromeCollapsed() {
        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertDoesNotExist()
    }

    private fun scrollContainer() = composeRule.onNode(
        hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    )

    private fun assertScrollClippedToSafeBounds() {
        val scroll = scrollContainer().fetchSemanticsNode().boundsInRoot
        val density = composeRule.activity.resources.displayMetrics.density
        val topLimit = statusBarDp * density
        val bottomLimit = safeBottomPx()
        assertTrue("scroll top ${scroll.top} inside status inset", scroll.top >= topLimit - 1f)
        assertTrue(
            "scroll bottom ${scroll.bottom} inside safe bottom $bottomLimit",
            scroll.bottom <= bottomLimit + 1f
        )
        assertTrue("scroll left ${scroll.left} inside screen", scroll.left >= -0.5f)
        assertTrue(
            "scroll right ${scroll.right} inside screen",
            scroll.right <= rootBounds().right + 0.5f
        )
    }

    private fun assertInsideSafeBounds(bounds: Rect, label: String) {
        val density = composeRule.activity.resources.displayMetrics.density
        val topLimit = statusBarDp * density
        val bottomLimit = safeBottomPx()
        assertTrue(
            "$label top ${bounds.top} below status inset $topLimit",
            bounds.top >= topLimit - 0.5f
        )
        assertTrue(
            "$label bottom ${bounds.bottom} above safe bottom $bottomLimit",
            bounds.bottom <= bottomLimit + 0.5f
        )
        assertTrue("$label left ${bounds.left} inside screen", bounds.left >= -0.5f)
        assertTrue(
            "$label right ${bounds.right} inside screen ${rootBounds().right}",
            bounds.right <= rootBounds().right + 0.5f
        )
    }

    private fun safeBottomPx(): Float {
        val density = composeRule.activity.resources.displayMetrics.density
        val root = rootBounds()
        return if (imeDp > 0f) {
            root.bottom - imeDp * density
        } else {
            root.bottom - navigationBarDp * density
        }
    }

    private fun rootBounds(): Rect = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        .maxBy { it.boundsInRoot.width * it.boundsInRoot.height }
        .boundsInRoot
}

package blue.mariner.mariner.tv.login

import android.content.Context
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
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
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.RecordingKeyboardController
import blue.mariner.mariner.tv.filledLogin
import blue.mariner.mariner.tv.loginFields
import blue.mariner.mariner.tv.setLogin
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
        composeRule.setLogin()
        composeRule.loginFields(1)[0]
            .performTextInput("http://media.example.invalid")
        composeRule.waitForIdle()
        applyKeyboardInsets()

        assertChromeCollapsed()
        val server = composeRule.loginFields(1)[0]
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
        assertCredentialSummaryAboveIme()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `keyboard up at 150 percent keeps credentials summary fields and connect above IME`() {
        assertCredentialSummaryAboveIme()
    }

    @Test
    fun `focused field survives keyboard insets and keeps input identity and text`() {
        val form = composeRule.setLogin(
            TvLoginUiState(
                serverAddress = "http://127.0.0.1:8787",
                username = "",
                password = ""
            )
        )
        val username = composeRule.loginFields(2)[0]
        username.performClick()
        username.assertIsFocused()
        username.performTextInput("alex")
        composeRule.waitForIdle()
        assertTrue(form.state.username == "alex")

        applyKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after IME")
        assertChromeCollapsed()

        clearKeyboardInsets()

        username.assertIsFocused()
        assertInsideSafeBounds(username.fetchSemanticsNode().boundsInRoot, "username after hide")
        username.performTextInput("2")
        composeRule.waitForIdle()
        assertTrue(form.state.username == "alex2")
        assertTrue(form.state.serverAddress == "http://127.0.0.1:8787")
    }

    @Test
    fun `focused password survives keyboard insets and keeps masked input identity`() {
        val form = composeRule.setLogin(
            TvLoginUiState(
                serverAddress = "http://127.0.0.1:8787",
                username = "alex",
                password = ""
            )
        )
        val password = composeRule.loginFields(2)[1]
        password.performClick()
        password.assertIsFocused()
        password.performTextInput("secret")
        composeRule.waitForIdle()
        assertTrue(form.state.password == "secret")

        applyKeyboardInsets()

        password.assertIsFocused()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "password after IME")
        assertChromeCollapsed()
        assertTrue(form.state.password == "secret")

        clearKeyboardInsets()

        password.assertIsFocused()
        assertInsideSafeBounds(password.fetchSemanticsNode().boundsInRoot, "password after hide")
        password.performTextInput("2")
        composeRule.waitForIdle()
        assertTrue(form.state.password == "secret2")
        assertTrue(form.state.username == "alex")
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
        assertWarningAndCredentialsAboveIme("http://media.example.invalid:7797/mount")

        clearKeyboardInsets()

        assertTrue(
            composeRule.onAllNodesWithText("http://media.example.invalid:7797/mount")
                .fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.loginFields(2)[0].assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1920dp-h1080dp")
    fun `enlarged display keyboard up keeps focused field and continue above IME`() {
        composeRule.setLogin()
        applyKeyboardInsets(imeDp = 240f)

        assertChromeCollapsed()
        val server = composeRule.loginFields(1)[0]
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
        assertCredentialRecovery()
    }

    @Test
    fun `zero reported IME inset yields error summary and keeps connect above keyboard`() {
        assertCredentialRecovery(zeroInset = true)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text zero IME inset yields error summary and keeps connect above keyboard`() {
        assertCredentialRecovery(zeroInset = true)
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic RTL zero IME inset yields error summary and keeps connect above keyboard`() {
        assertCredentialRecovery(rtl = true, zeroInset = true)
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp")
    fun `arabic RTL error recovery keeps focused password error and connect above IME`() {
        assertCredentialRecovery(rtl = true)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text error recovery keeps focused password error and connect above IME`() {
        assertCredentialRecovery()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 1.5f)
    fun `large text remote warning error keeps focused password and connect above IME`() {
        assertCredentialRecovery(server = "http://media.example.invalid:7797/mount")
    }

    @Test
    fun `remote cleartext warning and credentials stay above IME with comfortable margin`() {
        setCredentialsContent(serverAddress = "http://media.example.invalid")
        applyKeyboardInsets()

        assertChromeCollapsed()
        assertWarningAndCredentialsAboveIme("http://media.example.invalid")
    }

    private fun assertWarningAndCredentialsAboveIme(address: String) {
        val warning = composeRule
            .onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
            .assertIsDisplayed()
        assertAboveIme(warning.fetchSemanticsNode().boundsInRoot, "warning")
        val addresses = composeRule.onAllNodesWithText(address)
        assertTrue(addresses.fetchSemanticsNodes().isNotEmpty())
        addresses.fetchSemanticsNodes().forEachIndexed { index, node ->
            assertAboveIme(node.boundsInRoot, "warning address $index")
        }
        val fields = composeRule.loginFields(2)
        assertAboveIme(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        assertAboveIme(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertAboveIme(connect.fetchSemanticsNode().boundsInRoot, "connect")
    }

    @Test
    fun `remote warning with error scrolls to keep focused field error and connect above IME`() {
        assertCredentialRecovery(server = "http://media.example.invalid")
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp")
    fun `short focused server stays fully visible when IME opens resizes and advances`() {
        val error = context.getString(R.string.tvErrors_offline)
        composeRule.setLogin(
            TvLoginUiState(
                serverAddress = "http://media.example.invalid:7797/mount",
                username = "alex",
                password = "secret",
                errorMessage = error,
                errorTarget = TvLoginField.Server
            )
        )
        val server = composeRule.loginFields(1)[0]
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
        val credentials = composeRule.loginFields(2)
        credentials[0].assertIsFocused()
        assertFieldFullyVisible(credentials[0], "username after Next from server")
        assertConnectReachable()
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp")
    fun `short focused username and password stay fully visible through IME next and return`() {
        assertShortCredentialTraversal(resize = true)
    }

    @Test
    @Config(qualifiers = "w960dp-h360dp", fontScale = 1.5f)
    fun `short large text focused username stays fully visible while actions scroll`() {
        assertShortCredentialTraversal(resize = false)
    }

    private fun assertShortCredentialTraversal(resize: Boolean) {
        setCredentialsContent(
            serverAddress = "http://media.example.invalid:7797/mount",
            errorMessage = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        )
        val fields = composeRule.loginFields(2)
        fields[0].performClick()
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        val usernameHeight = fields[0].fetchSemanticsNode().boundsInRoot.height
        val passwordHeight = fields[1].fetchSemanticsNode().boundsInRoot.height
        applyKeyboardInsets(imeDp = 180f)
        assertFieldFullyVisible(fields[0], "focused username at 180dp IME", usernameHeight)
        if (resize) {
            applyKeyboardInsets(imeDp = 220f)
            assertFieldFullyVisible(fields[0], "focused username at 220dp IME", usernameHeight)
        }
        fields[0].performImeAction()
        composeRule.waitForIdle()
        fields[1].assertIsFocused()
        assertFieldFullyVisible(fields[1], "password after Next", passwordHeight)

        if (resize) {
            applyKeyboardInsets(imeDp = 140f)
            assertFieldFullyVisible(fields[1], "password after IME resize", passwordHeight)
        }
        fields[1].performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        fields[0].assertIsFocused()
        assertFieldFullyVisible(fields[0], "username after returning from password", usernameHeight)
        assertConnectReachable()
    }

    private fun assertConnectReachable() {
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
        connect.performScrollTo()
        composeRule.waitForIdle()
        connect.assertIsDisplayed()
    }

    @Test
    fun `ime next from server keeps editing through username and done submits`() {
        assertEditingJourney { performImeAction() }
    }

    @Test
    fun `hardware enter while editing keeps keyboard and submits from password`() {
        assertEditingJourney { performKeyInput { pressKey(Key.Enter) } }
    }

    private fun assertEditingJourney(advance: SemanticsNodeInteraction.() -> Unit) {
        val keyboard = RecordingKeyboardController()
        val form = composeRule.setLogin(keyboard = keyboard)
        val server = composeRule.loginFields(1)[0]
        server.performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        server.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        applyKeyboardInsets()
        assertEquals(1, keyboard.shows)
        val hidesBeforeNext = keyboard.hides

        server.advance()
        composeRule.waitForIdle()
        val credentials = composeRule.loginFields(2)
        credentials[0].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeNext, keyboard.hides)

        credentials[0].performTextInput("alex")
        composeRule.waitForIdle()
        credentials[0].advance()
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeNext, keyboard.hides)

        credentials[1].performTextInput("secret")
        composeRule.waitForIdle()
        credentials[1].advance()
        composeRule.waitForIdle()
        assertEquals(1, form.connects)
        assertEquals(1, keyboard.shows)
        assertTrue(keyboard.hides > hidesBeforeNext)
    }

    @Test
    fun `remote continue with keyboard closed advances without opening keyboard`() {
        val keyboard = RecordingKeyboardController()
        composeRule.setLogin(keyboard = keyboard)
        composeRule.loginFields(1)[0]
            .performTextInput("https://media.example.com")
        composeRule.waitForIdle()
        assertEquals(0, keyboard.shows)

        composeRule.onNodeWithText(context.getString(R.string.tvLogin_continue))
            .performClick()
        composeRule.waitForIdle()

        val credentials = composeRule.loginFields(2)
        credentials[0].assertIsFocused()
        assertEquals(0, keyboard.shows)

        credentials[0].performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        credentials[1].assertIsFocused()
        assertEquals(0, keyboard.shows)
    }

    @Test
    fun `incomplete password done keeps editing without closing keyboard`() {
        val keyboard = RecordingKeyboardController()
        val form = composeRule.setLogin(
            TvLoginUiState(
                serverAddress = "https://media.example.com",
                username = "alex",
                password = ""
            ),
            keyboard = keyboard
        )
        val fields = composeRule.loginFields(2)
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

        assertEquals(0, form.connects)
        password.assertIsFocused()
        assertEquals(1, keyboard.shows)
        assertEquals(hidesBeforeDone, keyboard.hides)
    }

    @Test
    fun `back dismisses active editing while preserving credentials and input`() {
        assertBackDismissesIme(editPassword = true)
    }

    @Test
    fun `back dismisses IME before navigating from credentials`() {
        assertBackDismissesIme(editPassword = false)
    }

    private fun assertBackDismissesIme(editPassword: Boolean) {
        val keyboard = RecordingKeyboardController()
        val owner = BackDispatcherFixture()
        val form = composeRule.setLogin(
            filledLogin,
            keyboard = keyboard,
            back = owner
        )
        val password = composeRule.loginFields(2)[1]
        if (editPassword) {
            password.performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
        }
        applyKeyboardInsets()
        if (editPassword) {
            password.performTextInput("x")
            composeRule.waitForIdle()
        }
        val expected = if (editPassword) "secretx" else "secret"
        assertEquals(expected, form.state.password)
        val hidesBeforeBack = keyboard.hides
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertTrue(keyboard.hides > hidesBeforeBack)
        assertEquals(expected, form.state.password)
        composeRule.onNodeWithText(
            context.getString(R.string.tvLogin_changeServer)
        ).assertIsDisplayed()
        if (editPassword) password.assertIsFocused()

        clearKeyboardInsets()
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertTrue(form.state.password.isEmpty())
        composeRule.onNodeWithText(
            context.getString(R.string.tvLogin_changeServer)
        ).assertDoesNotExist()
        composeRule.loginFields(1)[0].assertIsFocused()
        if (editPassword) assertEquals(1, keyboard.shows)
    }

    private fun assertCredentialSummaryAboveIme() {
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
        val fields = composeRule.loginFields(2)
        assertInsideSafeBounds(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        assertInsideSafeBounds(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        assertInsideSafeBounds(
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot,
            "connect"
        )
    }

    private fun assertCredentialRecovery(
        rtl: Boolean = false,
        zeroInset: Boolean = false,
        server: String = "http://127.0.0.1:8787"
    ) {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        setCredentialsContent(serverAddress = server, rtl = rtl, errorMessage = error)
        if (zeroInset) {
            applyKeyboardInsets(imeDp = 0f, imeVisible = true, visualImeDp = 240f)
        } else {
            applyKeyboardInsets()
        }
        val remote = ServerAddress.isCleartextRemote(server)
        val change = composeRule.onNodeWithText(context.getString(R.string.tvLogin_changeServer))
        if (remote) {
            composeRule.onNodeWithText(context.getString(R.string.tvLogin_cleartextWarning))
                .assertExists()
        } else {
            assertChromeCollapsed()
            composeRule.onNodeWithText(server).assertDoesNotExist()
            change.assertDoesNotExist()
        }
        fun check(bounds: Rect, label: String) {
            if (zeroInset) assertAboveVisualIme(bounds, label) else assertAboveIme(bounds, label)
        }
        val fields = composeRule.loginFields(2)
        fields[1].assertIsFocused()
        check(fields[0].fetchSemanticsNode().boundsInRoot, "username")
        check(fields[1].fetchSemanticsNode().boundsInRoot, "password")
        val message = composeRule.onNodeWithText(error).assertIsDisplayed()
        check(message.fetchSemanticsNode().boundsInRoot, "error message")
        val connect = composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        check(connect.fetchSemanticsNode().boundsInRoot, "connect")
        clearKeyboardInsets()
        fields[1].assertIsFocused()
        if (!remote) {
            composeRule.onNodeWithText(server).assertIsDisplayed()
            change.assertIsDisplayed().assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        }
        connect.assertIsDisplayed()
    }

    private fun setCredentialsContent(
        serverAddress: String,
        rtl: Boolean = false,
        errorMessage: String? = null
    ) {
        composeRule.setLogin(
            TvLoginUiState(
                serverAddress = serverAddress,
                username = "alex",
                password = "secret",
                errorMessage = errorMessage,
                errorTarget = if (errorMessage != null) TvLoginField.Password else null
            ),
            direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        )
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

    private fun clearKeyboardInsets() = applyKeyboardInsets(imeDp = 0f)

    private fun assertAboveVisualIme(bounds: Rect, label: String) {
        val root = assertScreenEdges(bounds, label)
        val visualTop =
            root.bottom - visualImeDp * composeRule.activity.resources.displayMetrics.density
        assertTrue(
            "$label bottom ${bounds.bottom} leaves a positive gap above visual keyboard $visualTop",
            bounds.bottom < visualTop - 0.5f
        )
    }

    private fun assertChromeCollapsed() {
        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_tagline)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_selfHostedNote))
            .assertDoesNotExist()
    }

    private fun assertInsideSafeBounds(bounds: Rect, label: String) =
        assertAboveIme(bounds, label, margin = 0.dp)

    private fun assertScreenEdges(bounds: Rect, label: String): Rect {
        val root = rootBounds()
        assertTrue("$label top ${bounds.top} inside screen", bounds.top >= root.top - 0.5f)
        assertTrue("$label left ${bounds.left} inside screen", bounds.left >= 0f)
        assertTrue(
            "$label right ${bounds.right} inside screen ${root.right}",
            bounds.right <= root.right + 0.5f
        )
        return root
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
        val root = assertScreenEdges(bounds, label)
        val safeBottom = root.bottom - imeDp * density
        assertTrue(
            "$label bottom ${bounds.bottom} at least ${margin.value}dp above safe bottom $safeBottom",
            bounds.bottom <= safeBottom - margin.value * density + 0.5f
        )
    }

    private fun rootBounds(): Rect = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        .maxBy { it.boundsInRoot.width * it.boundsInRoot.height }
        .boundsInRoot
}

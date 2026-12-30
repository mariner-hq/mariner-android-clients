package blue.mariner.mariner.login

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.ui.text.AnnotatedString
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.visual.captureContent
import java.io.File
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
    @Config(qualifiers = "en-w360dp-h640dp-mdpi")
    fun `compact phone keeps each sign in step and its next action visible`() {
        composeRule.showLogin()
        val server = composeRule.onAllNodes(hasSetTextAction())[0]
        server.performTextInput("https://media.example.org")
        val next = composeRule.onNodeWithText(context.getString(R.string.login_continue))
        next.assertIsDisplayed().assertIsEnabled()
        composeRule.captureContent(File("build/outputs/login/server.png"), 24)
        next.performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .assertIsDisplayed().assertIsNotEnabled()
        composeRule.captureContent(File("build/outputs/login/credentials.png"), 24)
    }

    @Test
    fun `fresh install opens server entry with branding and disabled continue`() {
        composeRule.showLogin()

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
        val form = composeRule.showLogin()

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
        assertEquals(1, form.connects)
    }

    @Test
    fun `first step heading does not repeat the Mariner title`() {
        composeRule.showLogin()

        val brand = context.getString(R.string.app_name)
        val title = context.getString(R.string.login_title)
        assertTrue(title.isNotBlank())
        assertFalse(title.contains(brand, ignoreCase = true))
        composeRule.onNodeWithText(brand).assertIsDisplayed()
        composeRule.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun `effective remote HTTP warning shows normalized address on both steps without secrets`() {
        composeRule.showLogin()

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
        composeRule.showLogin()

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
        val form = composeRule.showLogin()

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
        assertEquals(1, form.connects)
    }

    @Test
    fun `password done submits a first edit before recomposition`() {
        val form = composeRule.showLogin(credentials().copy(password = ""))
        replacePasswordAndSubmit("abc")
        composeRule.runOnIdle {
            assertTrue(form.state.password == "abc")
            assertEquals(1, form.connects)
        }
    }

    @Test
    fun `password done rejects a clear before recomposition`() {
        val form = composeRule.showLogin(credentials())
        replacePasswordAndSubmit("")
        composeRule.runOnIdle {
            assertTrue(form.state.password.isEmpty())
            assertEquals(0, form.connects)
        }
    }

    private fun replacePasswordAndSubmit(text: String) {
        val field = composeRule.onAllNodes(hasSetTextAction())[1].performClick()
        val config = field.fetchSemanticsNode().config
        val replace = requireNotNull(config[SemanticsActions.SetText].action)
        val done = requireNotNull(config[SemanticsActions.OnImeAction].action)
        composeRule.runOnIdle {
            assertTrue(replace(AnnotatedString(text)))
            assertTrue(done())
        }
    }

    @Test
    fun `password done does not submit when the form is incomplete`() {
        val form = composeRule.showLogin(credentials().copy(password = ""))

        val password = composeRule.onAllNodes(hasSetTextAction())[1]
        password.performClick()
        password.performImeAction()
        composeRule.waitForIdle()

        assertEquals(0, form.connects)
    }

    @Test
    fun `remembered server opens credentials and change server clears old password`() {
        val form = composeRule.showLogin(credentials())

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
        assertEquals("https://other.example.com", form.state.serverAddress)
        assertEquals("alex", form.state.username)
        assertEquals("", form.state.password)
        assertEquals(0, form.passwordCallbacks)

        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("https://other.example.com").assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp", fontScale = 1.5f)
    fun `compact large text keeps server credentials and primary action reachable`() {
        composeRule.showLogin()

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
        composeRule.showLogin()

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
        composeRule.showLogin()

        val brand = composeRule.onNodeWithText(context.getString(R.string.app_name))
            .fetchSemanticsNode().boundsInRoot
        val formTitle = composeRule.onNodeWithText(context.getString(R.string.login_title))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(brand.right <= formTitle.left)
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp")
    fun `tablet portrait stacks brand above a bounded form`() {
        composeRule.showLogin()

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
        composeRule.showLogin(credentials())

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
        val gateway = LoginSessionFixture()
        val viewModel = gateway.createViewModel()
        var continues = 0
        composeRule.setContent {
            val state by viewModel.uiState.collectAsState()
            MarinerTheme {
                LoginScreen(
                    state = state,
                    onServerAddressChange = viewModel::onServerAddressChange,
                    onUsernameChange = viewModel::onUsernameChange,
                    onPasswordChange = viewModel::onPasswordChange,
                    onConnect = viewModel::submit,
                    onContinueFromServer = {
                        continues += 1
                        viewModel.onContinueFromServer()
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
        assertEquals(0, gateway.signInCalls)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.login_invalidServer))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()
        composeRule.onAllNodes(hasSetTextAction())[0].assertIsFocused()
    }

    @Test
    fun `connection failure returns to focused editable server and clears password on edit`() {
        val form = composeRule.showLogin(credentials("https://media.exmple.com"))
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle {
            form.state = form.state.copy(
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
        assertEquals("https://media.example.com", form.state.serverAddress)
        assertEquals("", form.state.password)
    }

    @Test
    fun `system back returns from credentials to server then native back completes`() {
        val owner = BackDispatcherFixture()
        val form = LoginFormFixture(credentials())
        composeRule.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                form.Content()
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_username))
            .assertDoesNotExist()
        assertEquals(0, owner.nativeBacks)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, owner.nativeBacks)
    }

    @Test
    fun `restoration with empty state does not restore a stale credentials step`() {
        val form = LoginFormFixture(credentials())
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { form.Content() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { form.state = LoginUiState() }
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
        composeRule.showLogin(
            credentials().copy(isSubmitting = true, errorMessage = error, noticeMessage = notice)
        )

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
        composeRule.showLogin(sessionNotice = sessionNotice)

        composeRule.onNodeWithText(sessionNotice).assertIsDisplayed()
    }

    @Test
    fun `wrong credentials error offers retry action and keeps password focus`() {
        val error = context.getString(R.string.errors_invalidCredentialsFallback)
        val form = composeRule.showLogin(
            credentials().copy(errorMessage = error, failureTarget = LoginField.Password)
        )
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
        assertEquals(1, form.connects)
    }

    @Test
    fun `invalid server error returns to server entry and focuses address`() {
        composeRule.showLogin(
            credentials("not a valid address").copy(
                errorMessage = context.getString(R.string.login_invalidServer),
                failureTarget = LoginField.Server
            )
        )
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(1)
        fields[0].assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.login_invalidServer))
            .assertIsDisplayed()
    }

    @Test
    fun `missing username error focuses username field`() {
        composeRule.showLogin(
            credentials().copy(
                username = "",
                errorMessage = context.getString(R.string.login_missingFields),
                failureTarget = LoginField.Username
            )
        )
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic locale renders localized resources in RTL without hardcoded text`() {
        composeRule.showLogin(credentials(), rtl = true)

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
}

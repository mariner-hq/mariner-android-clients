package blue.mariner.mariner.login

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.localServerAccess
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    private val gateway = LoginSessionFixture()
    private val owner = BackDispatcherFixture()
    private val viewModel by lazy {
        gateway.createViewModel(InMemoryServerAddressPreferences("https://media.example.com"))
    }

    private fun showRoute() {
        composeRule.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                MarinerTheme { LoginRoute(viewModel = viewModel) }
            }
        }
    }

    @Test
    @Config(sdk = [37])
    fun `local password sign in explains access and cancel keeps the form editable`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).clearAllNetworks()
        viewModel.onServerAddressChange("https://media.local")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")
        showRoute()
        composeRule.onNodeWithText(context.getString(R.string.login_connect)).performClick()
        val rationale = context.getString(R.string.localNetwork_rationale)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText(rationale)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(rationale).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.localNetwork_cancel)).performClick()
        composeRule.onNodeWithText(rationale).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.login_connect)).assertIsEnabled()
        assertEquals(0, gateway.signInCalls)
    }

    @Test
    @Config(sdk = [37])
    fun `restored local session offers permission alongside offline controls`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).clearAllNetworks()
        var offlineClicks = 0
        composeRule.setContent {
            MarinerTheme {
                Column {
                    localServerAccess("http://192.168.1.5", signedIn = true)
                    MarinerSecondaryButton("Downloads", { offlineClicks++ })
                }
            }
        }
        val allow = context.getString(R.string.localNetwork_allow)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText(allow)).fetchSemanticsNodes().isNotEmpty()
        }
        val why = composeRule.onNodeWithText(context.getString(R.string.localNetwork_rationale))
        why.assertDoesNotExist()
        composeRule.onNodeWithText(allow).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText(context.getString(R.string.localNetwork_rationale)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.localNetwork_cancel)).performClick()
        why.assertDoesNotExist()
        composeRule.onNodeWithText("Downloads").performClick()
        composeRule.runOnIdle { assertEquals(1, offlineClicks) }
    }

    @Test
    @Config(sdk = [35])
    fun `older devices submit local passwords without a permission prompt`() {
        viewModel.onServerAddressChange("https://media.local")
        viewModel.onUsernameChange("alex")
        viewModel.onPasswordChange("secret")
        showRoute()
        composeRule.onNodeWithText(context.getString(R.string.login_connect)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, gateway.signInCalls)
    }

    @Test
    fun `dns failure from view model returns to editable server and drops password on change`() {
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Network(UnknownHostException("typo.example.com"))
        }
        showRoute()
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
        showRoute()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        composeRule.onNodeWithText("https://media.example.com").assertIsDisplayed()
        assertEquals(0, owner.nativeBacks)

        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, owner.nativeBacks)
    }

    @Test
    fun `back and change server clear stale credential error retry and focus server`() {
        gateway.signInHandler = { _, _, _ ->
            throw MarinerError.Server(401, "invalid username or password")
        }
        showRoute()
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

        composeRule.runOnIdle { owner.pressBack() }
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
}

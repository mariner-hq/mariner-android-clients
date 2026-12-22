package blue.mariner.mariner.account

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp")
class AccountSignOutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `account hosts sign out and confirmation names local media removal not server deletion`() {
        var signOuts = 0
        setAccountContent(onSignOut = { signOuts += 1 })

        openSignOutDialog()
        val title = context.getString(R.string.account_signOutTitle)
        val message = context.getString(R.string.account_signOutMessage)
        val confirm = context.getString(R.string.account_signOutConfirm)
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        assertTrue(message.contains("Downloaded media on this device"))
        assertTrue(message.contains("not deleted"))
        composeRule.onNode(hasText(confirm) and hasClickAction())
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()
    }

    @Test
    fun `cancel and back close confirmation without signing out`() {
        var signOuts = 0
        setAccountContent(onSignOut = { signOuts += 1 })
        val title = context.getString(R.string.account_signOutTitle)
        val cancel = context.getString(R.string.common_cancel)

        openSignOutDialog()
        composeRule.onAllNodesWithText(cancel)[1]
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()

        openSignOutDialog()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()
    }

    @Test
    fun `double tap confirm submits sign out once`() {
        var signOuts = 0
        setAccountContent(onSignOut = { signOuts += 1 })
        openSignOutDialog()

        val confirm = context.getString(R.string.account_signOutConfirm)
        composeRule.onNode(hasText(confirm) and hasClickAction()).performTouchInput {
            click()
            click()
        }
        composeRule.waitForIdle()
        assertEquals(1, signOuts)
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertDoesNotExist()
    }

    @Test
    fun `account switch clears stale confirmation and requires fresh confirmation`() {
        var state by mutableStateOf(loadedAccountState(context))
        var signOuts = 0
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onSignOut = { signOuts += 1 }
                )
            }
        }
        val title = context.getString(R.string.account_signOutTitle)
        openSignOutDialog()
        composeRule.onNodeWithText(title).assertIsDisplayed()

        composeRule.runOnIdle {
            state = loadedAccountState(context).copy(
                profile = accountProfileUi(context).copy(
                    userId = "user-2",
                    username = "other",
                    displayName = "Other Viewer"
                )
            )
        }
        composeRule.waitForIdle()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()

        openSignOutDialog()
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(profile = null) }
        composeRule.waitForIdle()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()

        composeRule.runOnIdle { state = loadedAccountState(context) }
        openSignOutDialog()
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.account_signOutConfirm)) and hasClickAction()
        ).performClick()
        assertEquals(1, signOuts)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp", fontScale = 1.5f)
    fun `compact large font keeps sign out and confirmation actions reachable`() {
        var signOuts = 0
        setAccountContent(onSignOut = { signOuts += 1 })
        openSignOutDialog()

        val title = context.getString(R.string.account_signOutTitle)
        composeRule.onNodeWithText(title)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutMessage))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.account_signOutConfirm)) and hasClickAction()
        ).performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onAllNodesWithText(context.getString(R.string.common_cancel))[1]
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNode(
            hasText(context.getString(R.string.account_signOutConfirm)) and hasClickAction()
        ).performClick()
        assertEquals(1, signOuts)
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h568dp", fontScale = 1.3f)
    fun `arabic compact layout shows localized confirmation strings`() {
        var signOuts = 0
        setAccountContent(onSignOut = { signOuts += 1 })
        composeRule.onNode(hasText(context.getString(R.string.common_signOut)) and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutMessage))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_cancel))[1]
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertDoesNotExist()
    }

    private fun setAccountContent(onSignOut: () -> Unit) {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context),
                    onBack = {},
                    onSignOut = onSignOut
                )
            }
        }
    }

    private fun openSignOutDialog() {
        composeRule.onNode(
            hasText(context.getString(R.string.common_signOut)) and hasClickAction()
        ).performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertIsDisplayed()
    }
}

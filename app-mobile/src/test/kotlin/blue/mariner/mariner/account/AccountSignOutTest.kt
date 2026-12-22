package blue.mariner.mariner.account

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.session.SessionSignOutFence
import org.junit.Assert.assertEquals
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
    fun `account sign out confirmation scopes offline copies to this account and device`() {
        var signOuts = 0
        setAccountContent(onSignOut = {
            signOuts += 1
            true
        })

        openSignOutDialog()
        val title = context.getString(R.string.account_signOutTitle)
        val message = context.getString(R.string.account_signOutMessage)
        val confirm = context.getString(R.string.account_signOutConfirm)
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNode(hasText(confirm) and hasClickAction())
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()
    }

    @Test
    fun `cancel and back close confirmation without signing out`() {
        var signOuts = 0
        setAccountContent(onSignOut = {
            signOuts += 1
            true
        })
        val title = context.getString(R.string.account_signOutTitle)
        val cancel = context.getString(R.string.common_cancel)

        openSignOutDialog()
        dialogNode(cancel)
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
        setAccountContent(onSignOut = {
            signOuts += 1
            true
        })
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
    fun `rejected sign out re-enables action for retry`() {
        var attempts = 0
        var acceptedFence: SessionSignOutFence? = null
        setAccountContent(onSignOut = { fence ->
            attempts += 1
            if (attempts > 1) acceptedFence = fence
            attempts > 1
        })
        val confirm = context.getString(R.string.account_signOutConfirm)

        openSignOutDialog()
        composeRule.onNode(hasText(confirm) and hasClickAction()).performClick()
        composeRule.waitForIdle()
        assertEquals(1, attempts)
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertDoesNotExist()
        composeRule.onNode(
            hasText(context.getString(R.string.common_signOut)) and hasClickAction()
        ).assertIsEnabled().performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertIsDisplayed()
        composeRule.onNode(hasText(confirm) and hasClickAction()).performClick()
        assertEquals(2, attempts)
        assertEquals(loadedAccountState(context).signOutFence, acceptedFence)
    }

    @Test
    fun `account switch clears stale confirmation and requires fresh confirmation`() {
        var state by mutableStateOf(loadedAccountState(context))
        var signOuts = 0
        var confirmedFence: SessionSignOutFence? = null
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onSignOut = { fence ->
                        signOuts += 1
                        confirmedFence = fence
                        true
                    }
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
                ),
                signOutFence = SessionSignOutFence(
                    serverUrl = "https://media.example.com",
                    userId = "user-2",
                    generation = 2L
                )
            )
        }
        composeRule.waitForIdle()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(title).assertDoesNotExist()

        openSignOutDialog()
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.runOnIdle {
            state = state.copy(profile = null, signOutFence = null)
        }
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
        assertEquals(loadedAccountState(context).signOutFence, confirmedFence)
    }

    @Test
    fun `same user re-login clears stale confirmation and submits the new generation`() {
        var state by mutableStateOf(loadedAccountState(context))
        var confirmedFence: SessionSignOutFence? = null
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onSignOut = { fence ->
                        confirmedFence = fence
                        true
                    }
                )
            }
        }
        val title = context.getString(R.string.account_signOutTitle)
        openSignOutDialog()
        composeRule.onNodeWithText(title).assertIsDisplayed()

        val freshFence = checkNotNull(state.signOutFence).copy(generation = 2L)
        composeRule.runOnIdle { state = state.copy(signOutFence = freshFence) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(title).assertDoesNotExist()

        openSignOutDialog()
        composeRule.onNode(
            hasText(context.getString(R.string.account_signOutConfirm)) and hasClickAction()
        ).performClick()
        assertEquals(freshFence, confirmedFence)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp", fontScale = 1.5f)
    fun `compact large font keeps sign out and confirmation actions reachable`() {
        var signOuts = 0
        setAccountContent(onSignOut = {
            signOuts += 1
            true
        })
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
        dialogNode(context.getString(R.string.common_cancel))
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
        setAccountContent(onSignOut = {
            signOuts += 1
            true
        })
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
        dialogNode(context.getString(R.string.common_cancel))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(0, signOuts)
        composeRule.onNodeWithText(context.getString(R.string.account_signOutTitle))
            .assertDoesNotExist()
    }

    private fun setAccountContent(onSignOut: (SessionSignOutFence) -> Boolean) {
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

    private fun dialogNode(text: String) = composeRule.onNode(
        hasText(text) and hasClickAction() and hasAnyAncestor(isDialog())
    )
}

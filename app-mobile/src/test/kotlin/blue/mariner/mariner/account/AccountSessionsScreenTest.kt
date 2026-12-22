package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h3600dp")
class AccountSessionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `sessions render loading empty error and retry states`() {
        var retries = 0
        var state by mutableStateOf(
            loadedAccountState(context).copy(
                sessions = emptyList(),
                sessionsLoaded = false,
                sessionsLoading = true
            )
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRetrySessions = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_loading))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                sessionsLoaded = true,
                sessionsLoading = false,
                sessionsError = null
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionsEmpty))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                sessionsLoaded = false,
                sessionsError = context.getString(R.string.account_sessionsLoadFailed)
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionsLoadFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `current session badge hides revoke and non-current revoke confirms`() {
        val revoked = mutableListOf<String>()
        val current = accountSessionUi(
            context,
            id = "current",
            title = "Living Room",
            isCurrent = true
        )
        val other = accountSessionUi(
            context,
            id = "other",
            title = "Chrome on macOS",
            isCurrent = false
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context, sessions = listOf(current, other)),
                    onBack = {},
                    onRevokeSession = { revoked += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionCurrent))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("Living Room")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Chrome on macOS").assertIsDisplayed()
        composeRule.onAllNodesWithText("Alex (@alex)")[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(current.createdLabel)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(current.lastSeenLabel)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(current.expiresLabel)[0].assertIsDisplayed()

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeSessionDescription, "Living Room")
        ).assertDoesNotExist()
        val otherDescription = context.getString(
            R.string.account_revokeSessionDescription,
            "Chrome on macOS"
        )
        composeRule.onNodeWithContentDescription(otherDescription)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_revokeSessionTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.account_revokeSessionMessage, "Chrome on macOS")
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.common_cancel))[1]
            .performClick()
        assertEquals(0, revoked.size)

        composeRule.onNodeWithContentDescription(otherDescription).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_revokeConfirm)).performClick()
        assertEquals(listOf("other"), revoked)
    }

    @Test
    fun `busy session disables revoke and inline action error retries`() {
        var retries = 0
        val current = accountSessionUi(context, id = "current", isCurrent = true)
        val other = accountSessionUi(context, id = "other", title = "Tablet")
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context, sessions = listOf(current, other)).copy(
                        busySessionIds = setOf("other"),
                        sessionsActionError = context.getString(R.string.account_sessionNotFound)
                    ),
                    onBack = {},
                    onRetrySessions = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionBusy))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeSessionDescription, "Tablet")
        ).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.account_sessionNotFound))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, retries)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h3600dp", fontScale = 1.3f)
    fun `arabic large font renders localized session card`() {
        val sessions = listOf(
            accountSessionUi(context, id = "current", title = "غرفة المعيشة", isCurrent = true),
            accountSessionUi(context, id = "other", title = "الجهاز اللوحي", isCurrent = false)
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context, sessions = sessions),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_sessionsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_sessionCurrent))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_revokeSessionDescription, "الجهاز اللوحي")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}

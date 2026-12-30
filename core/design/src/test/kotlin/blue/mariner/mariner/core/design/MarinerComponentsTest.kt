package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `primary button exposes label and disabled and loading states`() {
        var clicks = 0
        composeRule.setMarinerContent {
            Column {
                MarinerPrimaryButton(
                    text = "Connect",
                    onClick = { clicks += 1 }
                )
                MarinerPrimaryButton(
                    text = "Unavailable",
                    onClick = { clicks += 1 },
                    enabled = false
                )
                MarinerPrimaryButton(
                    text = "Connecting",
                    onClick = { clicks += 1 },
                    loading = true,
                    leadingIcon = MarinerIcon.Server
                )
            }
        }

        composeRule.onNodeWithText("Connect").assertTargetHeight()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, clicks)

        composeRule.onNodeWithText("Unavailable").assertIsNotEnabled()
        composeRule.onNodeWithText("Connecting").assertIsNotEnabled()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo.Indeterminate
                )
            )
    }

    @Test
    fun `secondary button exposes label and responds to clicks`() {
        var clicks = 0
        composeRule.setMarinerContent {
            Column {
                MarinerSecondaryButton(
                    text = "Close",
                    onClick = { clicks += 1 }
                )
                MarinerSecondaryButton(
                    text = "Disabled",
                    onClick = { clicks += 1 },
                    enabled = false
                )
            }
        }

        composeRule.onNodeWithText("Close").assertTargetHeight()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, clicks)

        composeRule.onNodeWithText("Disabled").assertIsNotEnabled()
    }

    @Test
    fun `secondary button destructive variant keeps accessible clickable target`() {
        var clicks = 0
        composeRule.setMarinerContent {
            MarinerSecondaryButton(
                text = "Delete",
                onClick = { clicks += 1 },
                destructive = true
            )
        }

        composeRule.onNodeWithText("Delete").assertTargetHeight()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `message renders title and message and invokes action`() {
        var actions = 0
        composeRule.setMarinerContent {
            MarinerMessage(
                title = "Nothing to watch yet",
                message = "Add a library in Mariner and refresh.",
                actionText = "Try again",
                onAction = { actions += 1 }
            )
        }

        composeRule.onNodeWithText("Nothing to watch yet").assertHeading()
        composeRule.onNodeWithText("Add a library in Mariner and refresh.").assertIsDisplayed()
        composeRule.onNodeWithText("Try again").assertTargetHeight()
            .performClick()
        assertEquals(1, actions)
    }

    @Test
    fun `message hides action when no handler is supplied`() {
        composeRule.setMarinerContent {
            MarinerMessage(
                title = "Empty",
                message = "Nothing here yet.",
                actionText = "Refresh"
            )
        }

        composeRule.onNodeWithText("Refresh").assertDoesNotExist()
    }

    @Test
    fun `inline error renders message and retry action`() {
        var retries = 0
        composeRule.setMarinerContent {
            MarinerInlineError(
                message = "Could not connect to the server.",
                retryText = "Try again",
                onRetry = { retries += 1 }
            )
        }

        composeRule.onNode(
            hasText("Could not connect to the server.") and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Try again").assertTargetHeight()
            .assertHasClickAction()
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `loading exposes content description and minimum target`() {
        composeRule.setMarinerContent {
            MarinerLoading(contentDescription = "Loading library")
        }

        composeRule.onNodeWithContentDescription("Loading library").assertTargetHeight()
    }
}

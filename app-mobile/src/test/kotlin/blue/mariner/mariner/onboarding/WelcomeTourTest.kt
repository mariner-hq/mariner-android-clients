package blue.mariner.mariner.onboarding

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
@Config(qualifiers = "w600dp-h2000dp")
class WelcomeTourTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `tour advances backs skips and finishes with accessible progress`() {
        var finishes = 0
        composeRule.setContent {
            MarinerTheme {
                WelcomeTour(
                    isSaving = false,
                    saveFailed = false,
                    onFinish = { finishes += 1 },
                    onRetrySave = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_title))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.app_name))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Body))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_stepOf, 1, 5))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_back)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_stepOf, 2, 5))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.onboarding_skip))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, finishes)

        repeat(4) {
            composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
                .performClick()
        }
        assertEquals(1, finishes)
        composeRule.onNodeWithText(context.getString(R.string.onboarding_stepOf, 5, 5))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_done)).performClick()
        assertEquals(2, finishes)
    }

    @Test
    fun `saving disables controls and failure shows retryable localized error`() {
        var finishes = 0
        var retries = 0
        var saving by mutableStateOf(false)
        var saveFailed by mutableStateOf(false)
        composeRule.setContent {
            MarinerTheme {
                WelcomeTour(
                    isSaving = saving,
                    saveFailed = saveFailed,
                    onFinish = { finishes += 1 },
                    onRetrySave = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next)).performClick()
        composeRule.runOnIdle { saving = true }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_back))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_skip))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .assertIsNotEnabled()

        composeRule.runOnIdle {
            saving = false
            saveFailed = true
        }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_saveError))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, retries)

        composeRule.runOnIdle { saving = true }
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_skip))
            .assertIsNotEnabled()
        assertEquals(0, finishes)
    }

    @Test
    fun `reduced motion step changes need no animation`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MarinerTheme {
                WelcomeTour(
                    isSaving = false,
                    saveFailed = false,
                    onFinish = {},
                    onRetrySave = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next)).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic large font renders localized tour and touch targets`() {
        composeRule.setContent {
            MarinerTheme {
                WelcomeTour(
                    isSaving = false,
                    saveFailed = false,
                    onFinish = {},
                    onRetrySave = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.onboarding_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Body))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.onboarding_skip))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
    }
}

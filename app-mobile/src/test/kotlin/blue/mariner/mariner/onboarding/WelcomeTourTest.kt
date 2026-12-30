package blue.mariner.mariner.onboarding

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSecondaryButton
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
@Config(qualifiers = "w600dp-h2000dp")
class WelcomeTourTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun showTour(
        saving: () -> Boolean = { false },
        failed: () -> Boolean = { false },
        onFinish: () -> Unit = {},
        onRetry: () -> Unit = {}
    ) {
        composeRule.setContent {
            MarinerTheme {
                WelcomeTour(
                    isSaving = saving(),
                    saveFailed = failed(),
                    onFinish = onFinish,
                    onRetrySave = onRetry
                )
            }
        }
    }

    @Test
    fun `tour advances backs skips and finishes with accessible progress`() {
        var finishes = 0
        showTour(onFinish = { finishes += 1 })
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
        showTour(
            saving = { saving },
            failed = { saveFailed },
            onFinish = { finishes += 1 },
            onRetry = { retries += 1 }
        )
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
        showTour()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next)).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
    }

    @Test
    fun `system back steps back finishes on first step and ignores saving`() {
        var finishes = 0
        var saving by mutableStateOf(false)
        showTour(saving = { saving }, onFinish = { finishes += 1 })
        composeRule.waitForIdle()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        fun pressBack() {
            composeRule.waitForIdle()
            composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
        }

        composeRule.runOnIdle { saving = true }
        composeRule.waitForIdle()
        pressBack()
        assertEquals(0, finishes)
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()

        composeRule.runOnIdle { saving = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
        composeRule.runOnIdle { saving = true }
        composeRule.waitForIdle()
        pressBack()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()

        composeRule.runOnIdle { saving = false }
        composeRule.waitForIdle()
        pressBack()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()
        pressBack()
        assertEquals(1, finishes)
    }

    @Test
    fun `welcome tour host hides underlying content and blocks its actions`() {
        var clicks = 0
        var show by mutableStateOf(true)
        composeRule.setContent {
            MarinerTheme {
                WelcomeTourHost(
                    showTour = show,
                    isSaving = false,
                    saveFailed = false,
                    onFinish = {},
                    onRetrySave = {}
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MarinerSecondaryButton(
                            text = "Underlying home action",
                            onClick = { clicks += 1 }
                        )
                    }
                }
            }
        }
        composeRule.onAllNodesWithText("Underlying home action").assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.onboarding_title))
            .assertIsDisplayed()

        composeRule.runOnIdle { show = false }
        composeRule.onNodeWithText("Underlying home action").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `welcome tour dialog exposes modal semantics and owns focus`() {
        showTour()
        composeRule.waitForIdle()
        val focused = SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)
        composeRule.onNode(focused).assertExists()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog))
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w320dp-h568dp")
    fun `compact tour places progress above the step and keeps next in view`() {
        showTour()
        val progress = composeRule.onNodeWithText(
            context.getString(R.string.onboarding_stepOf, 1, 5)
        )
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val step = composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(progress.bottom < step.top)
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h320dp-land", fontScale = 2f)
    fun `advancing a scrolled Arabic tour reveals the next heading at double font size`() {
        showTour()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step2Title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_back))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_step1Title))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `tablet tour actions are centered within the first run form width`() {
        showTour()
        val dialog = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog))
        val next = composeRule.onNodeWithText(context.getString(R.string.onboarding_next))
            .fetchSemanticsNode().boundsInRoot
        assertEquals(dialog.fetchSemanticsNode().boundsInRoot.center.x, next.center.x, 1f)
        val maxWidth = with(composeRule.density) { MarinerSpacing.authFormMaxWidth.toPx() }
        assertTrue(next.width <= maxWidth)
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic large font renders localized tour and touch targets`() {
        showTour()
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

package blue.mariner.mariner.core.design

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerIconButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `icon button exposes localized label target and click`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerIconButton(
                    icon = MarinerIcon.Search,
                    contentDescription = "Search",
                    onClick = { clicks += 1 }
                )
            }
        }
        composeRule.onNodeWithContentDescription("Search")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `disabled icon button stays labeled and prevents click`() {
        var clicks = 0
        composeRule.setContent {
            MarinerTheme {
                MarinerIconButton(
                    icon = MarinerIcon.More,
                    contentDescription = "More",
                    onClick = { clicks += 1 },
                    enabled = false
                )
            }
        }
        composeRule.onNodeWithContentDescription("More")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        assertEquals(0, clicks)
    }
}

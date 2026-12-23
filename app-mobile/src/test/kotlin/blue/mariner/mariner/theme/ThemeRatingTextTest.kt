package blue.mariner.mariner.theme

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.discovery.DetailLayoutMetrics
import blue.mariner.mariner.discovery.DetailMetadataSection
import blue.mariner.mariner.discovery.DetailMetadataUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeRatingTextTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetRuntime() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `show rating text capability and kid profile hide rating metadata`() {
        MarinerThemeRuntime.reset()
        assertFalse(shouldShowRatingText("kid"))
        assertTrue(shouldShowRatingText("standard"))
    }

    @Test
    fun `detail metadata hides content rating when theme capability is off`() {
        val ratingLabel = context.getString(R.string.detail_contentRating)
        val rows = listOf(
            DetailMetadataUi(context.getString(R.string.detail_year), "2016"),
            DetailMetadataUi(ratingLabel, "PG-13", isRating = true)
        )
        composeRule.setContent {
            MarinerTheme {
                DetailMetadataSection(
                    title = context.getString(R.string.detail_details),
                    rows = rows
                )
            }
        }
        composeRule.onNodeWithText(ratingLabel).assertIsDisplayed()

        composeRule.runOnIdle {
            MarinerThemeRuntime.apply(
                sampleHiddenRatingTheme()
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ratingLabel).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.detail_year)).assertIsDisplayed()
    }

    @Test
    fun `detail hero metadata line hides rating when capability is off`() {
        val rows = listOf(
            DetailMetadataUi("Year", "2016", isHero = true),
            DetailMetadataUi("Content rating", "PG-13", isRating = true, isHero = true),
            DetailMetadataUi("Runtime", "116 min", isHero = true)
        )
        assertEquals(
            "2016, PG-13, 116 min",
            DetailLayoutMetrics.heroMetadataLine(rows, showRatingText = true, separator = ", ")
        )
        assertEquals(
            "2016, 116 min",
            DetailLayoutMetrics.heroMetadataLine(rows, showRatingText = false, separator = ", ")
        )
    }

    @Test
    fun `shouldShowRatingText follows active snapshot capability`() {
        MarinerThemeRuntime.apply(sampleHiddenRatingTheme())
        assertFalse(shouldShowRatingText("standard"))
        assertFalse(shouldShowRatingText("kid"))
    }

    private fun sampleHiddenRatingTheme(): blue.mariner.mariner.core.api.ResolvedTheme =
        blue.mariner.mariner.core.api.ResolvedTheme(
            id = "quiet",
            name = "Quiet",
            capabilities = blue.mariner.mariner.core.api.ThemeCapabilities(showRatingText = false)
        )
}

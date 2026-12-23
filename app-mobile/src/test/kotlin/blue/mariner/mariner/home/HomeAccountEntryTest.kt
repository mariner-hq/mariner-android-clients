package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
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
@Config(qualifiers = "w600dp-h1600dp")
class HomeAccountEntryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `home masthead exposes account search and more with secondary entries kept in sheet`() {
        var accounts = 0
        var searches = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(hasLibraries = true))
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onSearch = { searches += 1 },
                    onOpenAccount = { accounts += 1 }
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, accounts)
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .performClick()
        assertEquals(2, accounts)
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_search))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, searches)
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.home_downloadsDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_openParties),
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).assertDoesNotExist()
    }

    @Test
    fun `account entry is absent when callback is not supplied`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex"),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_search))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1600dp", fontScale = 1.3f)
    fun `arabic large font keeps account entry reachable`() {
        var opened = 0
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(displayName = "Alex"),
                    onRetry = {},
                    onRefresh = {},
                    onOpenAccount = { opened += 1 }
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, opened)
    }
}

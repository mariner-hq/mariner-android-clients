package blue.mariner.mariner.account

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h3600dp")
class AccountAppearanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun themeState(
        selectedThemeId: String? = "paper",
        selectingTheme: Boolean = false,
        selectingThemeId: String? = null,
        catalogError: String? = null,
        selectionError: String? = null,
        loading: Boolean = false,
        visible: Boolean = true
    ): AccountThemeUi = AccountThemeUi(
        visible = visible,
        loading = loading,
        options = listOf(
            AccountThemeOptionUi("paper", "Paper", "Warm paper"),
            AccountThemeOptionUi("midnight", "Midnight", null)
        ),
        selectedThemeId = selectedThemeId,
        selectingTheme = selectingTheme,
        selectingThemeId = selectingThemeId,
        catalogError = catalogError,
        selectionError = selectionError
    )

    @Test
    fun `engine disabled hides appearance picker and uses server default`() {
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(
                        theme = themeState(visible = false)
                    ),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_appearance))
            .assertDoesNotExist()
        composeRule.onNodeWithText("Paper").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.account_serverDefaultTheme))
            .assertDoesNotExist()
    }

    @Test
    fun `appearance lists options with selection and callbacks`() {
        val selected = mutableListOf<String?>()
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(theme = themeState()),
                    onBack = {},
                    onSelectTheme = { selected += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_appearance))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_serverDefaultTheme))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.account_serverDefaultThemeDescription)
        )
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paper").assertIsDisplayed()
            .assert(hasClickAction())
            .assertIsSelected()
            .performClick()
        composeRule.onNodeWithText("Warm paper").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight").performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_serverDefaultTheme))
            .performClick()
        assertEquals(listOf("paper", "midnight", null), selected)
        composeRule.onNodeWithText(context.getString(R.string.account_themeSelected))
            .assertIsDisplayed()
    }

    @Test
    fun `appearance shows loading error retry busy and selection error states`() {
        var retries = 0
        var state by mutableStateOf(
            loadedAccountState(context).copy(theme = themeState(loading = true))
        )
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = state,
                    onBack = {},
                    onRetryThemeCatalog = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_themeLoading))
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                theme = themeState(
                    catalogError = context.getString(R.string.account_themeLoadError)
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.account_themeLoadError))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .performClick()
        assertEquals(1, retries)

        composeRule.runOnIdle {
            state = state.copy(
                theme = themeState(
                    selectingTheme = true,
                    selectingThemeId = "paper",
                    selectionError = context.getString(R.string.account_themeSaveError)
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.account_themeSaveError))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_themeApplying))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paper").assertIsNotEnabled()
        composeRule.onNodeWithText("Midnight").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h3600dp", fontScale = 1.4f)
    fun `appearance card supports RTL and large fonts`() {
        var selected: String? = "unchanged"
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context).copy(theme = themeState()),
                    onBack = {},
                    onSelectTheme = { selected = it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.account_appearance))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paper").assertIsDisplayed().performClick()
        assertEquals("paper", selected)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.account_avatarDescription, "Alex Rivera")
        )
            .assertIsDisplayed()
    }

    @Test
    fun `appearance selected label meets contrast in dark and light palettes`() {
        val dark = MarinerThemeSnapshot.MarinerDark
            .contrastRatio("accent-sea-glass", "surface-container-high")
        val light = MarinerThemeSnapshot.MarinerLight
            .contrastRatio("accent-sea-glass", "surface-container-high")
        assertTrue((dark ?: 0.0) >= 4.5)
        assertTrue((light ?: 0.0) >= 4.5)
    }
}

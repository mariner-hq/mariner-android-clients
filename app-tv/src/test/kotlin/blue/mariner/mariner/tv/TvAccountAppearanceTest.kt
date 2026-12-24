package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.account.TvAccountThemeOptionUi
import blue.mariner.mariner.tv.account.TvAccountThemeUi
import java.io.File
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
@Config(qualifiers = "w960dp-h1200dp")
class TvAccountAppearanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun profile() = TvSignedInProfile(
        displayName = "Alex Rivera",
        username = "alex",
        serverUrl = "https://media.example.com",
        isAdmin = false,
        personaKind = "standard",
        maxContentRating = null,
        avatarKey = null
    )

    private fun themeState(
        selectedThemeId: String? = "paper",
        selectingTheme: Boolean = false,
        selectingThemeId: String? = null,
        catalogError: String? = null,
        selectionError: String? = null,
        loading: Boolean = false,
        visible: Boolean = true
    ): TvAccountThemeUi = TvAccountThemeUi(
        visible = visible,
        loading = loading,
        options = listOf(
            TvAccountThemeOptionUi("paper", "Paper", "Warm paper"),
            TvAccountThemeOptionUi("midnight", "Midnight", null)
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
                TvAccountScreen(
                    profile = profile(),
                    onSignOut = {},
                    onBack = {},
                    theme = themeState(visible = false)
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_appearance))
            .assertDoesNotExist()
        composeRule.onNodeWithText("Paper").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarDescription, "Alex Rivera")
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w960dp-h540dp-mdpi")
    fun `remote moves from profile to default then across paired theme choices`() {
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(profile(), onSignOut = {}, onBack = {}, theme = themeState())
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        val paper = composeRule.onNodeWithText("Paper")
        val midnight = composeRule.onNodeWithText("Midnight")
        paper.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        midnight.assertIsFocused().assertIsDisplayed()
        val left = paper.fetchSemanticsNode().boundsInRoot
        val right = midnight.fetchSemanticsNode().boundsInRoot
        assertTrue(left.right < right.left)
        assertEquals(left.top, right.top)
        assertEquals(left.bottom, right.bottom)
        val image = composeRule.onRoot().captureToImage()
        val pixels = image.toPixelMap()
        val edge = left.top.toInt() + 1
        assertEquals(MarinerPalette.SurfaceContainerHigh, pixels[left.center.x.toInt(), edge])
        assertEquals(MarinerPalette.PortLight, pixels[right.center.x.toInt(), edge])
        image.asAndroidBitmap().writeTvPreview(
            File(tvPreviewDirectory("tv-account-previews"), "appearance.png")
        )
    }

    @Test
    fun `appearance lists options with selected semantics and remote center callbacks`() {
        val selected = mutableListOf<String?>()
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(),
                    onSignOut = {},
                    onBack = {},
                    theme = themeState(),
                    onSelectTheme = { selected += it }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_appearance))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.tvAccount_serverDefaultThemeDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Paper")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasClickAction())
            .assertIsSelected()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithText("Paper").assertIsFocused()
        composeRule.onNodeWithText("Paper").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals(listOf<String?>("paper"), selected)
        composeRule.onNodeWithText("Warm paper").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotSelected()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .performScrollTo()
            .performClick()
        assertEquals(listOf("paper", "midnight", null), selected)
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_themeSelected))
            .assertIsDisplayed()
    }

    @Test
    fun `appearance shows loading error retry busy and selection error states`() {
        var retries = 0
        var state by mutableStateOf(
            themeState(loading = true)
        )
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = profile(),
                    onSignOut = {},
                    onBack = {},
                    theme = state,
                    onRetryThemeCatalog = { retries += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_themeLoading))
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.runOnIdle {
            state = themeState(
                catalogError = context.getString(R.string.tvAccount_themeLoadError)
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_themeLoadError))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .performClick()
        assertEquals(1, retries)

        composeRule.runOnIdle {
            state = themeState(
                selectingTheme = true,
                selectingThemeId = "paper",
                selectionError = context.getString(R.string.tvAccount_themeSaveError)
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_themeSaveError))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_themeApplying))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paper")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithText("Midnight")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h1400dp", fontScale = 1.4f)
    fun `appearance supports rtl and large fonts with accessible avatar`() {
        var selected: String? = "unchanged"
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 1.4f)
            ) {
                MarinerTheme {
                    TvAccountScreen(
                        profile = profile(),
                        onSignOut = {},
                        onBack = {},
                        theme = themeState(),
                        onSelectTheme = { selected = it }
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_appearance))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Paper")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals("paper", selected)
        val paper = composeRule.onNodeWithText("Paper").fetchSemanticsNode().boundsInRoot
        val midnight = composeRule.onNodeWithText("Midnight").fetchSemanticsNode().boundsInRoot
        assertTrue(paper.bottom < midnight.top)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarDescription, "Alex Rivera")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
    }

    @Test
    fun `selected theme label meets contrast in dark and light palettes`() {
        val dark = blue.mariner.mariner.core.design.MarinerThemeSnapshot.MarinerDark
            .contrastRatio("accent-sea-glass", "surface-container-high")
        val light = blue.mariner.mariner.core.design.MarinerThemeSnapshot.MarinerLight
            .contrastRatio("accent-sea-glass", "surface-container-high")
        assertTrue((dark ?: 0.0) >= 4.5)
        assertTrue((light ?: 0.0) >= 4.5)
    }
}

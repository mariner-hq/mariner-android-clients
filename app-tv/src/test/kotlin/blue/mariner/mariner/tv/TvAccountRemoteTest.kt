package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.account.TvAccountThemeOptionUi
import blue.mariner.mariner.tv.account.TvAccountThemeUi
import blue.mariner.mariner.tv.navigation.TvDestination
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import blue.mariner.mariner.tv.navigation.contentFrame
import blue.mariner.mariner.tv.navigation.railItemTag
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-mdpi")
class TvAccountRemoteTest {
    @get:Rule
    val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var theme by mutableStateOf(TvAccountThemeUi(visible = true, loading = true))
    private var error by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var activations = 0

    private fun account(rtl: Boolean, picker: Boolean, scale: Float = 2f) {
        rule.setContent {
            TvTestDirection(rtl) {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    MarinerTheme {
                        TvNavigationShell(
                            selected = TvPrimaryDestination.Account,
                            contentFrame = TvDestination.Account.contentFrame,
                            showRail = true,
                            onSelectTab = {}
                        ) {
                            TvAccountScreen(
                                profile = accountProfile(avatarKey = "38"),
                                onSignOut = {},
                                onBack = {},
                                avatarPickerOpen = picker,
                                avatarError = error,
                                isSavingAvatar = busy,
                                onSelectAvatar = { activations++ },
                                onSelectTheme = { activations++ },
                                theme = theme
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `sign out confirmation can return to stay before entering rail`() {
        theme = TvAccountThemeUi()
        account(rtl = false, picker = false)
        rule.pressFocused(Key.DirectionDown)
        val signOut = rule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
        signOut.assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        val stay = rule.onNodeWithText(context.getString(R.string.tvAccount_staySignedIn))
        stay.assertIsFocused()
        rule.pressFocused(Key.DirectionRight)
        signOut.assertIsFocused()
        rule.pressFocused(Key.DirectionLeft)
        stay.assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        signOut.assertIsFocused()
    }

    @Test
    fun `paired themes move back across row before entering rail`() {
        theme = TvAccountThemeUi(
            visible = true,
            options = listOf(
                TvAccountThemeOptionUi("paper", "Paper", null),
                TvAccountThemeOptionUi("midnight", "Midnight", null)
            )
        )
        account(rtl = false, picker = false, scale = 1f)
        rule.pressFocused(Key.DirectionDown)
        rule.pressFocused(Key.DirectionDown)
        rule.onNodeWithText("Paper").assertIsFocused()
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Midnight").assertIsFocused()
        rule.pressFocused(Key.DirectionLeft)
        rule.onNodeWithText("Paper").assertIsFocused()
        rule.pressFocused(Key.DirectionLeft)
        rule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account)).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "de-rDE-w960dp-h540dp-mdpi")
    fun `theme selection returns to long named choice after saving`() {
        val name = "Mitternachtskino mit kontrastreichen Untertiteln"
        theme = TvAccountThemeUi(
            visible = true,
            options = listOf(TvAccountThemeOptionUi("midnight", name, null))
        )
        account(rtl = false, picker = false)
        rule.pressFocused(Key.DirectionDown)
        rule.pressFocused(Key.DirectionDown)
        val choice = rule.onNodeWithText(name)
        choice.assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        assertEquals(1, activations)
        rule.runOnIdle { theme = theme.copy(selectingTheme = true, selectingThemeId = "midnight") }
        choice.assertIsNotEnabled()
        rule.pressFocused(Key.DirectionCenter)
        assertEquals(1, activations)
        rule.runOnIdle {
            theme =
                theme.copy(
                    selectingTheme = false,
                    selectingThemeId = null,
                    selectedThemeId = "midnight"
                )
        }
        capture("theme-saved")
        choice.assertIsFocused().assertIsDisplayed()
        assertFalse(rule.textLayoutOf(name).hasVisualOverflow)
        rule.pressFocused(Key.DirectionDown)
        rule.onNodeWithText(context.getString(R.string.tvCommon_signOut)).assertIsFocused()
    }

    @Test
    fun `late theme error leaves deliberate rail focus in place`() {
        account(rtl = false, picker = false)
        rule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange)).assertIsFocused()
        rule.pressFocused(Key.DirectionLeft)
        val rail = rule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account))
        rail.assertIsFocused()
        rule.runOnIdle {
            theme = TvAccountThemeUi(
                visible = true,
                catalogError = context.getString(R.string.tvAccount_themeLoadError)
            )
        }
        capture("theme-error")
        rail.assertIsFocused()
        rule.pressFocused(Key.DirectionRight)
        rail.assertIsNotFocused()
    }

    @Test
    @Config(qualifiers = "de-rDE-w960dp-h540dp-mdpi")
    fun `German storage warning leaves full focused avatar at double text size`() =
        checkPicker(rtl = false)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-mdpi")
    fun `Arabic storage warning leaves full focused avatar at double text size`() =
        checkPicker(rtl = true)

    private fun checkPicker(rtl: Boolean) {
        account(rtl, picker = true)
        val warning = context.getString(R.string.tvAccount_profileNotStored)
        rule.pressFocused(if (rtl) Key.DirectionLeft else Key.DirectionRight)
        val zaina = rule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarPortraitZaina)
        )
        zaina.assertIsFocused()
        rule.pressFocused(Key.DirectionCenter)
        assertEquals(1, activations)
        rule.runOnIdle { busy = true }
        zaina.assertIsNotEnabled()
        rule.pressFocused(Key.DirectionCenter)
        assertEquals(1, activations)
        rule.runOnIdle {
            busy = false
            error = warning
        }
        capture("avatar-${if (rtl) "ar" else "de"}")
        rule.onNodeWithText(warning).assertIsDisplayed()
        assertFalse(rule.textLayoutOf(warning).hasVisualOverflow)
        val focused = zaina.assertIsFocused().fetchSemanticsNode()
        assertEquals(focused.size.height.toFloat(), focused.boundsInRoot.height, 1f)
        rule.pressFocused(if (rtl) Key.DirectionRight else Key.DirectionLeft)
        rule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarPortraitNour)
        ).assertIsFocused().assertIsDisplayed()
        val toward = if (rtl) Key.DirectionRight else Key.DirectionLeft
        rule.pressFocused(toward)
        rule.onNodeWithContentDescription(
            context.getString(R.string.tvAccount_avatarUseInitials)
        ).assertIsFocused()
        rule.pressFocused(toward)
        rule.onNodeWithTag(railItemTag(TvPrimaryDestination.Account)).assertIsFocused()
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureToImage().asAndroidBitmap().writeTvPreview(
            File(tvPreviewDirectory("tv-account-previews"), "$name.png")
        )
    }
}

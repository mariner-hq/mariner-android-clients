package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.account.TvAccountThemeOptionUi
import blue.mariner.mariner.tv.account.TvAccountThemeUi
import blue.mariner.mariner.tv.login.TvLoginField
import blue.mariner.mariner.tv.navigation.TvContentFrame
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvAccessPreviewTest {
    @get:Rule
    val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun capture(name: String) {
        rule.captureTvPreview("tv-access-previews", "$name.png", 960, 540, 4)
        assertInsideTvSafeCrop(
            name,
            rule.onNode(isFocused()).getUnclippedBoundsInRoot(),
            fivePercentSafeCrop(rule.onRoot().getUnclippedBoundsInRoot())
        )
    }

    @Test
    fun `first run keeps the server field visible`() {
        rule.setLogin()
        rule.loginFields(1)[0].assertIsFocused()
        capture("server")
    }

    @Test
    fun `credentials support remote focus through to Connect`() {
        rule.setLogin(filledLogin)
        rule.loginFields(2)[0].assertIsFocused()
        capture("credentials")
        rule.pressFocused(Key.DirectionDown)
        rule.pressFocused(Key.DirectionDown)
        rule.onNodeWithText(context.getString(R.string.tvLogin_connect)).assertIsFocused()
        capture("connect")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp", fontScale = 2f)
    fun `enlarged credential recovery keeps password in view`() {
        val error = context.getString(R.string.tvErrors_invalidCredentialsFallback)
        rule.setLogin(
            filledLogin.copy(errorMessage = error, errorTarget = TvLoginField.Password),
            direction = LayoutDirection.Rtl
        )
        rule.loginFields(2)[1].assertIsFocused()
        capture("credentials-rtl-200")
        rule.onNodeWithText(error).assertIsDisplayed()
        val safe = fivePercentSafeCrop(rule.onRoot().getUnclippedBoundsInRoot())
        listOf(R.string.tvLogin_title, R.string.tvLogin_connect).forEach { id ->
            val label = context.getString(id)
            assertInsideTvSafeCrop(
                label,
                rule.onNodeWithText(label).getUnclippedBoundsInRoot(),
                safe
            )
        }
    }

    private fun account(theme: TvAccountThemeUi, picker: Boolean = false) {
        rule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalInputModeManager provides TvRemoteInputMode) {
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Account,
                        showRail = true,
                        onSelectTab = {},
                        contentFrame = TvContentFrame.Safe,
                        modifier = Modifier.background(MarinerPalette.Background)
                    ) {
                        TvAccountScreen(
                            profile = accountProfile(),
                            theme = theme,
                            avatarPickerOpen = picker,
                            onSignOut = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `profile leads into paired theme choices`() {
        account(
            TvAccountThemeUi(
                visible = true,
                options = listOf(
                    TvAccountThemeOptionUi("paper", "Paper", "Warm light surfaces"),
                    TvAccountThemeOptionUi("night", "Night", "Dark backgrounds")
                ),
                selectedThemeId = "night"
            )
        )
        capture("profile")
        val signOut = context.getString(R.string.tvCommon_signOut)
        assertInsideTvSafeCrop(
            signOut,
            rule.onNodeWithText(signOut).getUnclippedBoundsInRoot(),
            fivePercentSafeCrop(rule.onRoot().getUnclippedBoundsInRoot())
        )
        repeat(2) { rule.pressFocused(Key.DirectionDown) }
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Night").assertIsFocused()
        capture("appearance")
    }

    @Test
    fun `avatar selection opens on initials`() {
        account(TvAccountThemeUi(), picker = true)
        capture("avatars")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp", fontScale = 2f)
    fun `sign out opens on the safe choice at double type`() {
        account(TvAccountThemeUi())
        capture("profile-200")
        rule.pressFocused(Key.DirectionDown)
        rule.pressFocused(Key.DirectionCenter)
        rule.onNodeWithText(context.getString(R.string.tvAccount_staySignedIn)).assertIsFocused()
        capture("confirm-200")
    }
}

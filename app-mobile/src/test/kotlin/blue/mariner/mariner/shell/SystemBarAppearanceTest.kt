package blue.mariner.mariner.shell

import android.content.res.Configuration
import android.os.Build
import android.os.Looper
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import blue.mariner.mariner.MainActivity
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.testing.ShellWireFixtures
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
class SystemBarAppearanceTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val harness = ProductionShellTestHarness(composeRule)
    private val context get() = harness.context
    private val server get() = harness.server

    @Before
    fun setUp() = harness.setUp()

    @After
    fun tearDown() = harness.tearDown()

    @Test
    fun `resolved theme background drives status and navigation icon appearance at runtime`() {
        val scenario = harness.launch()
        harness.awaitLogin()
        assertSystemBars(scenario, useLightIcons = true)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = true)

        applyTheme(
            scenario,
            ResolvedTheme(
                id = "paper",
                name = "Paper",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc"
                )
            )
        )
        assertSystemBars(scenario, useLightIcons = false)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = false)

        applyTheme(
            scenario,
            ResolvedTheme(
                id = "light-declared-dark-background",
                name = "Dark Background",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#112233"
                )
            )
        )
        assertSystemBars(scenario, useLightIcons = true)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = true)

        applyTheme(
            scenario,
            ResolvedTheme(
                id = "mid-gray-background",
                name = "Mid Gray Background",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#999999"
                )
            )
        )
        assertSystemBars(scenario, useLightIcons = false)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = false)

        applyTheme(
            scenario,
            ResolvedTheme(
                id = "dark-declared-light-background",
                name = "Light Background",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#faf7f2"
                )
            )
        )
        assertSystemBars(scenario, useLightIcons = false)

        scenario.onActivity { activity ->
            MarinerThemeRuntime.reset()
        }
        idleMainLooper()
        assertSystemBars(scenario, useLightIcons = true)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = true)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.N])
    fun `api 24 to 25 keeps opaque navigation fallback when launched light`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
        val scenario = harness.launch()
        assertSystemBars(scenario, useLightIcons = false)
        dispatchConfigurationChange(scenario)
        assertSystemBars(scenario, useLightIcons = false)
        scenario.onActivity { activity ->
            assertEquals(
                MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark).toArgb(),
                activity.window.navigationBarColor
            )
            assertTrue(
                activity.window.navigationBarColor != android.graphics.Color.TRANSPARENT
            )
        }
    }

    @Test
    fun `signing out resets system bar appearance to the embedded dark theme`() {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        awaitThemeBootCompleted()
        applyTheme(
            scenario,
            ResolvedTheme(
                id = "paper",
                name = "Paper",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc"
                )
            )
        )
        assertSystemBars(scenario, useLightIcons = false)

        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .performClick()
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()
        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            server.requestsTo("/api/v1/auth/logout").isNotEmpty()
        }
        idleMainLooper()
        assertSystemBars(scenario, useLightIcons = true)
    }

    private fun applyTheme(scenario: ActivityScenario<MainActivity>, theme: ResolvedTheme) {
        scenario.onActivity {
            MarinerThemeRuntime.apply(theme)
        }
        idleMainLooper()
    }

    private fun dispatchConfigurationChange(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val configuration = Configuration(activity.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    Configuration.UI_MODE_NIGHT_YES
            }
            activity.window.decorView.dispatchConfigurationChanged(configuration)
        }
        idleMainLooper()
    }

    private fun assertSystemBars(scenario: ActivityScenario<MainActivity>, useLightIcons: Boolean) {
        scenario.onActivity { activity ->
            val controller = WindowCompat.getInsetsController(
                activity.window,
                activity.window.decorView
            )
            assertEquals(!useLightIcons, controller.isAppearanceLightStatusBars)
            assertEquals(
                !useLightIcons && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                controller.isAppearanceLightNavigationBars
            )
            assertEquals(android.graphics.Color.TRANSPARENT, activity.window.statusBarColor)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                assertEquals(
                    android.graphics.Color.TRANSPARENT,
                    activity.window.navigationBarColor
                )
            } else {
                assertEquals(
                    MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark).toArgb(),
                    activity.window.navigationBarColor
                )
                assertFalse(controller.isAppearanceLightNavigationBars)
            }
        }
    }

    private fun awaitThemeBootCompleted() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            server.requestsTo("/api/v1/theme/boot.js").isNotEmpty()
        }
        idleMainLooper()
    }

    private fun idleMainLooper() {
        repeat(4) {
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

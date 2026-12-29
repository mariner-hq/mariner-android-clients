package blue.mariner.mariner.shell

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Build
import android.view.WindowInsets
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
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
import blue.mariner.mariner.language.AppLocale
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.MarinerLocaleResources
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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

    @Before
    fun setUp() = harness.setUp()

    @After
    fun tearDown() = harness.tearDown()

    @Test
    fun `resolved theme background drives status and navigation icon appearance at runtime`() {
        val scenario = harness.launch()
        harness.awaitLogin()
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )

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
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFFF8FAFC)
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFFF8FAFC)
        )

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
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = Color(0xFF112233)
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = Color(0xFF112233)
        )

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
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFF999999)
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFF999999)
        )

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
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFFFAF7F2)
        )

        scenario.onActivity { activity ->
            MarinerThemeRuntime.reset()
        }
        idleMainLooper()
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )
    }

    @Test
    fun `rtl locale recreation keeps rendered inset backgrounds and icons in sync`() {
        val scenario = harness.launch()
        harness.awaitLogin()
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
        switchLocale(scenario, AppLocale.AR)
        scenario.recreate()
        composeRule.waitForIdle()
        idleMainLooper()
        harness.awaitLogin()
        scenario.onActivity { activity ->
            assertEquals(
                "ar",
                activity.resources.configuration.locales[0].language
            )
            assertEquals(
                android.view.View.LAYOUT_DIRECTION_RTL,
                activity.resources.configuration.layoutDirection
            )
        }
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFFF8FAFC)
        )

        applyTheme(
            scenario,
            ResolvedTheme(
                id = "night",
                name = "Night",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#112233"
                )
            )
        )
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = Color(0xFF112233)
        )

        scenario.onActivity { MarinerThemeRuntime.reset() }
        idleMainLooper()
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.N])
    fun `api 24 to 25 keeps opaque navigation fallback with light theme`() {
        val scenario = harness.launch()
        harness.awaitLogin()
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
        idleMainLooper()
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = MarinerPalette.backgroundFor(
                MarinerThemeSnapshot.MarinerLight
            )
        )
        dispatchConfigurationChange(scenario)
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = MarinerPalette.backgroundFor(
                MarinerThemeSnapshot.MarinerLight
            )
        )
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
        harness.awaitThemeBootCompleted()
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
        assertSystemBars(
            scenario,
            useLightIcons = false,
            expectedBackground = Color(0xFFF8FAFC),
            statusBleedsPhoto = true
        )

        harness.selectTab(blue.mariner.mariner.navigation.PrimaryDestination.Account)
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.awaitAccountSectionsLoaded()
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()
        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        harness.awaitServerRequest("/api/v1/auth/logout")
        idleMainLooper()
        assertSystemBars(
            scenario,
            useLightIcons = true,
            expectedBackground = MarinerPalette.Background
        )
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

    private fun assertSystemBars(
        scenario: ActivityScenario<MainActivity>,
        useLightIcons: Boolean,
        expectedBackground: Color,
        statusBleedsPhoto: Boolean = false
    ) {
        composeRule.waitForIdle()
        scenario.onActivity { activity -> applySyntheticInsets(activity) }
        composeRule.waitForIdle()
        idleMainLooper()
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
            assertRenderedInsetBackgrounds(
                activity,
                expectedBackground.toArgb(),
                statusBleedsPhoto = statusBleedsPhoto
            )
        }
    }

    private fun switchLocale(scenario: ActivityScenario<MainActivity>, locale: AppLocale) {
        scenario.onActivity { activity ->
            val javaLocale = locale.javaLocale
            Locale.setDefault(javaLocale)
            android.os.LocaleList.setDefault(android.os.LocaleList(javaLocale))
            AppLocaleRuntime.effectiveLocale = locale
            (activity.applicationContext as MarinerLocaleResources)
                .applyLocaleResources(javaLocale)
        }
        idleMainLooper()
    }

    private fun applySyntheticInsets(activity: MainActivity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val bar = syntheticBarInsetPx(activity)
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, bar, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, bar))
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, bar, 0, bar))
            .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
    }

    private fun assertRenderedInsetBackgrounds(
        activity: MainActivity,
        expected: Int,
        statusBleedsPhoto: Boolean = false
    ) {
        val bar = syntheticBarInsetPx(activity)
        val decor = activity.window.decorView
        assertTrue("Decor view must be laid out", decor.width > 0 && decor.height > 0)

        val background = requireNotNull(decor.background) { "Window background missing" }
        val previousBounds = android.graphics.Rect(background.bounds)
        val windowBitmap = Bitmap.createBitmap(
            decor.width,
            decor.height,
            Bitmap.Config.ARGB_8888
        )
        val windowCanvas = Canvas(windowBitmap)
        background.setBounds(0, 0, decor.width, decor.height)
        background.draw(windowCanvas)
        background.bounds = previousBounds
        assertEquals(
            "Status inset window background",
            expected,
            windowBitmap.getPixel(decor.width / 2, (bar / 2).coerceAtLeast(1))
        )
        assertEquals(
            "Navigation inset window background",
            expected,
            windowBitmap.getPixel(decor.width / 2, decor.height - 1 - (bar / 2))
        )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val rendered = Bitmap.createBitmap(
            decor.width,
            decor.height,
            Bitmap.Config.ARGB_8888
        )
        decor.draw(Canvas(rendered))
        val statusPixel = rendered.getPixel(decor.width / 2, (bar / 2).coerceAtLeast(1))
        if (statusBleedsPhoto) {
            // Loaded Home paints its cinematic photograph behind the status
            // bar with a theme-aware top scrim. Keep the rendered strip light
            // enough for the dark status icons selected for this light theme.
            assertTrue(
                "Status inset photo bleed must preserve light-theme contrast: " +
                    Color(statusPixel).luminance(),
                Color(statusPixel).luminance() >= 0.75f
            )
        } else {
            assertEquals(
                "Status inset rendered background",
                expected,
                statusPixel
            )
        }
        assertEquals(
            "Navigation inset rendered background",
            expected,
            rendered.getPixel(decor.width / 2, decor.height - 1 - (bar / 2))
        )
    }

    private fun syntheticBarInsetPx(activity: MainActivity): Int =
        (24 * activity.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun idleMainLooper() = harness.idleMainLooper()
}

package blue.mariner.mariner.playback

import android.os.Build
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import blue.mariner.mariner.LocalSystemBarAppearanceOwner
import blue.mariner.mariner.MainActivity
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.shell.ProductionShellTestHarness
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
class PlaybackSystemBarsOwnershipTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val harness = ProductionShellTestHarness(composeRule)
    private var showPlayback by mutableStateOf(false)
    private var latestBackdrop: Color? = null

    @Before
    fun setUp() {
        showPlayback = false
        latestBackdrop = null
        harness.setUp()
    }

    @After
    fun tearDown() = harness.tearDown()

    @Test
    fun `light to dark theme change during playback stays on media bars and exits to dark`() {
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )

        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)

        applyTheme(scenario, MarinerThemeSnapshot.MarinerDark)
        assertPlaybackBars(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark),
            expectDarkIcons = false
        )
    }

    @Test
    fun `dark to light and reset changes during playback stay on media bars and exit current`() {
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerDark)
        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)

        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        assertPlaybackBars(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )

        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)

        scenario.onActivity { MarinerThemeRuntime.reset() }
        awaitUi()
        assertPlaybackBars(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark),
            expectDarkIcons = false
        )
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.N])
    fun `api 24 playback hides bars and exit restores current theme with nav fallback`() {
        val darkFallback = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark).toArgb()
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )
        scenario.onActivity { activity ->
            assertEquals(darkFallback, activity.window.navigationBarColor)
            assertFalse(
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .isAppearanceLightNavigationBars
            )
        }

        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)
        scenario.onActivity { activity ->
            assertEquals(darkFallback, activity.window.navigationBarColor)
        }

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )
        scenario.onActivity { activity ->
            assertEquals(darkFallback, activity.window.navigationBarColor)
        }
    }

    @Test
    fun `background restores bars behavior and latest theme then foreground resumes playback`() {
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)

        applyTheme(scenario, MarinerThemeSnapshot.MarinerDark)
        assertPlaybackBars(scenario)

        scenario.moveToState(Lifecycle.State.CREATED)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark),
            expectDarkIcons = false
        )

        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )

        scenario.moveToState(Lifecycle.State.RESUMED)
        awaitUi()
        assertPlaybackBars(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )
    }

    @Test
    fun `pause restores bars and resume returns playback to immersive`() {
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        setPlayback(scenario, active = true)
        assertPlaybackBars(scenario)

        scenario.moveToState(Lifecycle.State.STARTED)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )

        scenario.moveToState(Lifecycle.State.RESUMED)
        awaitUi()
        assertPlaybackBars(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )
    }

    @Test
    fun `touch exploration keeps bars visible while playback is active`() {
        val scenario = launchPlaybackHost()
        applyTheme(scenario, MarinerThemeSnapshot.MarinerLight)
        setTouchExploration(scenario, enabled = true)

        setPlayback(scenario, active = true)
        assertPlaybackAppearance(scenario)
        assertSystemBarsRestored(scenario)

        setTouchExploration(scenario, enabled = false)
        assertPlaybackBars(scenario)

        setTouchExploration(scenario, enabled = true)
        assertPlaybackAppearance(scenario)
        assertSystemBarsRestored(scenario)

        setPlayback(scenario, active = false)
        assertWindowTheme(
            scenario,
            expectedBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight),
            expectDarkIcons = true
        )
    }

    private fun launchPlaybackHost(): ActivityScenario<MainActivity> {
        val scenario = harness.launch()
        harness.awaitLogin()
        scenario.onActivity { activity ->
            activity.setContent {
                CompositionLocalProvider(
                    LocalSystemBarAppearanceOwner provides activity.systemBarAppearanceOwner
                ) {
                    MarinerTheme {
                        if (showPlayback) {
                            val media = playbackMediaColors()
                            SideEffect { latestBackdrop = media.backdrop }
                            PlaybackScopedSystemBars(backdrop = media.backdrop)
                        }
                    }
                }
            }
        }
        awaitUi()
        return scenario
    }

    private fun applyTheme(
        scenario: ActivityScenario<MainActivity>,
        snapshot: MarinerThemeSnapshot
    ) {
        scenario.onActivity { MarinerThemeRuntime.apply(snapshot, cache = false) }
        awaitWindow(scenario)
    }

    private fun setPlayback(scenario: ActivityScenario<MainActivity>, active: Boolean) {
        composeRule.runOnUiThread { showPlayback = active }
        awaitUi()
    }

    private fun setTouchExploration(scenario: ActivityScenario<MainActivity>, enabled: Boolean) {
        scenario.onActivity { activity ->
            val manager = requireNotNull(
                activity.getSystemService(AccessibilityManager::class.java)
            )
            shadowOf(manager).setTouchExplorationEnabled(enabled)
        }
        awaitUi()
    }

    private fun assertPlaybackBars(scenario: ActivityScenario<MainActivity>) {
        assertPlaybackAppearance(scenario)
        assertSystemBarsHidden(scenario)
    }

    private fun assertPlaybackAppearance(scenario: ActivityScenario<MainActivity>) {
        awaitUi()
        scenario.onActivity { activity ->
            val backdrop = requireNotNull(latestBackdrop) { "Playback backdrop missing" }
            assertTrue(
                "Playback backdrop must stay dark",
                backdrop.luminance() < 0.05f
            )
            assertEquals(1f, backdrop.alpha)
            assertWindowBackground(activity, backdrop.toArgb())
            assertIconAppearance(activity, expectDarkIcons = false)
        }
    }

    private fun assertWindowTheme(
        scenario: ActivityScenario<MainActivity>,
        expectedBackground: Color,
        expectDarkIcons: Boolean
    ) {
        awaitWindow(scenario)
        scenario.onActivity { activity ->
            assertWindowBackground(activity, expectedBackground.toArgb())
            assertIconAppearance(activity, expectDarkIcons)
            assertSystemBarsRestored(activity)
        }
    }

    private fun assertSystemBarsHidden(scenario: ActivityScenario<MainActivity>) {
        awaitUi()
        scenario.onActivity { activity ->
            assertSystemBarsHidden(activity)
        }
    }

    private fun assertSystemBarsRestored(scenario: ActivityScenario<MainActivity>) {
        awaitUi()
        scenario.onActivity { activity -> assertSystemBarsRestored(activity) }
    }

    private fun awaitWindow(scenario: ActivityScenario<MainActivity>) {
        // A paused host has no resumed Compose root. Drain its window callbacks directly.
        if (scenario.state == Lifecycle.State.RESUMED) {
            awaitUi()
        } else {
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun awaitUi() {
        composeRule.waitForIdle()
        repeat(4) { shadowOf(Looper.getMainLooper()).idle() }
        composeRule.waitForIdle()
    }
}

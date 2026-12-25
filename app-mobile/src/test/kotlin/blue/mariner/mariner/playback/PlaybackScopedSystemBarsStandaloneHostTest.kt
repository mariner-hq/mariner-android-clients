package blue.mariner.mariner.playback

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import org.junit.After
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
class PlaybackScopedSystemBarsStandaloneHostTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var showPlayback by mutableStateOf(false)

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `standalone host scopes bars while mounted and restores latest theme on exit`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
        composeRule.setContent {
            MarinerTheme {
                if (showPlayback) {
                    PlaybackScopedSystemBars(backdrop = Color(0xFF131314))
                }
            }
        }
        composeRule.runOnUiThread { showPlayback = true }
        awaitUi()
        assertSystemBarsHidden(composeRule.activity)
        assertWindowBackground(
            composeRule.activity,
            Color(0xFF131314).toArgb(),
            checkRendered = false
        )
        assertIconAppearance(composeRule.activity, expectDarkIcons = false)

        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerDark, cache = false)
        }
        awaitUi()
        assertSystemBarsHidden(composeRule.activity)

        composeRule.runOnUiThread { showPlayback = false }
        awaitUi()
        assertSystemBarsRestored(composeRule.activity)
        assertWindowBackground(
            composeRule.activity,
            MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark).toArgb(),
            checkRendered = false
        )
        assertIconAppearance(composeRule.activity, expectDarkIcons = false)
    }

    private fun awaitUi() {
        composeRule.waitForIdle()
        repeat(4) { shadowOf(Looper.getMainLooper()).idle() }
        composeRule.waitForIdle()
    }
}

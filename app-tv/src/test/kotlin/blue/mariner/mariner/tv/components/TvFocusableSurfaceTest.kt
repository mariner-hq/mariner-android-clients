package blue.mariner.mariner.tv.components

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import kotlin.math.abs
import org.junit.After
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
@Config(qualifiers = "w960dp-h540dp")
class TvFocusableSurfaceTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun reset() {
        MarinerThemeRuntime.reset()
    }

    private fun portLightPixelCount(node: SemanticsNodeInteraction): Int {
        val pixels = node.captureToImage().toPixelMap()
        val portLight = MarinerPalette.PortLight
        var count = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (
                    abs(color.red - portLight.red) < 0.03f &&
                    abs(color.green - portLight.green) < 0.03f &&
                    abs(color.blue - portLight.blue) < 0.03f
                ) {
                    count += 1
                }
            }
        }
        return count
    }

    @Test
    fun `focus scale respects reduced motion and focus state`() {
        assertEquals(1.04f, tvFocusScale(true, true, true, false), 0.0001f)
        assertEquals(1f, tvFocusScale(true, true, true, true), 0.0001f)
        assertEquals(1f, tvFocusScale(false, true, true, false), 0.0001f)
        assertEquals(1f, tvFocusScale(true, false, true, false), 0.0001f)
        assertEquals(1f, tvFocusScale(true, true, false, false), 0.0001f)
    }

    @Test
    fun `initial focus before interaction collection draws focus ring immediately`() {
        composeRule.setContent {
            MarinerTheme {
                val requester = remember { FocusRequester() }
                DisposableEffect(Unit) {
                    requester.requestFocus()
                    onDispose {}
                }
                TvFocusableSurface(
                    onClick = {},
                    modifier = Modifier.focusRequester(requester)
                ) {
                    Text("Target")
                }
            }
        }
        composeRule.waitForIdle()

        val target = composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(target) > 100)
    }

    @Test
    fun `focus ring follows focus state and clears when focus moves away`() {
        val firstFocus = FocusRequester()
        val secondFocus = FocusRequester()
        composeRule.setContent {
            MarinerTheme {
                Row(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
                    TvFocusableSurface(
                        onClick = {},
                        modifier = Modifier.focusRequester(firstFocus)
                    ) {
                        Text("First")
                    }
                    TvFocusableSurface(
                        onClick = {},
                        modifier = Modifier.focusRequester(secondFocus)
                    ) {
                        Text("Second")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val first = composeRule.onNodeWithText("First")
        val second = composeRule.onNodeWithText("Second")
        assertEquals(0, portLightPixelCount(first))
        assertEquals(0, portLightPixelCount(second))

        composeRule.runOnIdle { firstFocus.requestFocus() }
        composeRule.waitForIdle()
        first.assertIsFocused()
        assertTrue(portLightPixelCount(first) > 100)
        assertEquals(0, portLightPixelCount(second))

        composeRule.runOnIdle { secondFocus.requestFocus() }
        composeRule.waitForIdle()
        second.assertIsFocused()
        assertEquals(0, portLightPixelCount(first))
        assertTrue(portLightPixelCount(second) > 100)
    }

    @Test
    fun `remote center key keeps single TV focus target and ring through activation`() {
        val requester = FocusRequester()
        var clicks = 0
        var loading by mutableStateOf(false)
        val remoteInputMode = object : InputModeManager {
            override val inputMode: InputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode): Boolean = true
        }
        composeRule.setContent {
            MarinerTheme {
                CompositionLocalProvider(LocalInputModeManager provides remoteInputMode) {
                    TvFocusableSurface(
                        onClick = {
                            clicks += 1
                            loading = true
                        },
                        modifier = Modifier.focusRequester(requester),
                        stateDescription = if (loading) "Loading" else null,
                        liveRegionMode = if (loading) LiveRegionMode.Polite else null,
                        idleBorder = null
                    ) {
                        Text("Target")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { requester.requestFocus() }
        composeRule.waitForIdle()
        val target = composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(target) > 100)

        val decor = composeRule.activity.window.decorView
        composeRule.runOnUiThread {
            decor.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(composeRule.onNodeWithText("Target")) > 100)

        composeRule.runOnUiThread {
            decor.dispatchKeyEvent(
                KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
            )
        }
        composeRule.waitForIdle()
        assertEquals(1, clicks)
        composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(composeRule.onNodeWithText("Target")) > 100)
        val config = composeRule.onNodeWithText("Target").fetchSemanticsNode().config
        assertEquals("Loading", config[SemanticsProperties.StateDescription])
        assertEquals(LiveRegionMode.Polite, config[SemanticsProperties.LiveRegion])

        repeat(2) {
            composeRule.runOnUiThread {
                decor.dispatchKeyEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
                )
                decor.dispatchKeyEvent(
                    KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
                )
            }
            composeRule.waitForIdle()
        }
        assertEquals(3, clicks)
        composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(composeRule.onNodeWithText("Target")) > 100)
    }

    @Test
    fun `loading semantics and border updates keep focus target and ring stable`() {
        val requester = FocusRequester()
        var loading by mutableStateOf(false)
        composeRule.setContent {
            MarinerTheme {
                TvFocusableSurface(
                    onClick = {},
                    modifier = Modifier.focusRequester(requester),
                    stateDescription = if (loading) "Loading" else null,
                    liveRegionMode = if (loading) LiveRegionMode.Polite else null,
                    idleBorder = null
                ) {
                    Text("Target")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { requester.requestFocus() }
        composeRule.waitForIdle()
        val target = composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(target) > 100)

        composeRule.runOnIdle { loading = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(target) > 100)
        composeRule.onNodeWithText("Target").fetchSemanticsNode().config.let { config ->
            assertEquals(
                "Loading",
                config[SemanticsProperties.StateDescription]
            )
            assertEquals(
                LiveRegionMode.Polite,
                config[SemanticsProperties.LiveRegion]
            )
        }

        composeRule.runOnIdle { loading = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Target").assertIsFocused()
        assertTrue(portLightPixelCount(target) > 100)
    }
}

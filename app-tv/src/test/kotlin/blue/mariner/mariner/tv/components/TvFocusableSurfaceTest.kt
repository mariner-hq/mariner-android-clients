package blue.mariner.mariner.tv.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
    val composeRule = createComposeRule()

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
}

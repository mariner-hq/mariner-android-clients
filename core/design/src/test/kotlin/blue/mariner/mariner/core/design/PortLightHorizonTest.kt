package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortLightHorizonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetTheme() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `beacon aligns with the real Port Light lantern window`() {
        val markSize = 88f
        val size = Size(400f, markSize * 2.65f)
        val beacon = PortLightHorizonGeometry.beaconOffset(size, markSize)

        assertEquals(400f / 2f - markSize * 0.19f, beacon.x, 0.001f)
        assertEquals(size.height / 2f, beacon.y, 0.001f)

        val markCenter = androidx.compose.ui.geometry.Offset(
            size.width / 2f,
            size.height / 2f + markSize * PortLightHorizonGeometry.MARK_OFFSET_Y_FRACTION
        )
        val window = androidx.compose.ui.geometry.Offset(
            markCenter.x - markSize / 2f + markSize * 0.31f,
            markCenter.y - markSize / 2f + markSize * 0.42f
        )
        assertEquals(window.x, beacon.x, 0.001f)
        assertEquals(window.y, beacon.y, 0.001f)
    }

    @Test
    fun `beacon tracks the mark at other mark sizes and widths`() {
        val markSize = 126f
        val size = Size(600f, markSize * 2.65f)
        val beacon = PortLightHorizonGeometry.beaconOffset(size, markSize)

        assertEquals(300f - 126f * 0.19f, beacon.x, 0.001f)
        assertEquals(size.height / 2f, beacon.y, 0.001f)
        assertEquals(2.65f, PortLightHorizonGeometry.FRAME_HEIGHT_FACTOR)
    }

    @Test
    fun `horizon renders decoratively by default and exposes a description when supplied`() {
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.size(width = 320.dp, height = 240.dp)) {
                    PortLightHorizon(
                        modifier = Modifier.testTag("horizon"),
                        markSize = 88.dp
                    )
                }
                PortLightHorizon(
                    markSize = 64.dp,
                    contentDescription = "Night sea"
                )
            }
        }

        composeRule.onNodeWithTag("horizon").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Night sea").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Night sea").assertCountEquals(1)
    }

    @Test
    fun `horizon renders in light custom and reduced transparency modes`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight)
        composeRule.setContent {
            MarinerTheme {
                Box(modifier = Modifier.size(width = 480.dp, height = 320.dp)) {
                    PortLightHorizon(
                        modifier = Modifier.testTag("light-horizon"),
                        markSize = 96.dp,
                        reduceTransparency = true
                    )
                }
            }
        }

        composeRule.onNodeWithTag("light-horizon").assertIsDisplayed()
    }
}

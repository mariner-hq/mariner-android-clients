package blue.mariner.mariner.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerThemeRuntimeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetRuntime() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `applying a theme snapshot recomposes palette and material scheme`() {
        var background = Color.Unspecified
        var schemeBackground = Color.Unspecified
        var schemePrimary = Color.Unspecified
        var schemeOnSurface = Color.Unspecified
        var primary = Color.Unspecified
        composeRule.setContent {
            MarinerTheme {
                background = MarinerPalette.Background
                primary = MarinerPalette.Primary
                schemeBackground = MaterialTheme.colorScheme.background
                schemePrimary = MaterialTheme.colorScheme.primary
                schemeOnSurface = MaterialTheme.colorScheme.onSurface
                Text("theme probe")
            }
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFF131314), background)
        assertEquals(Color(0xFF131314), schemeBackground)
        assertEquals(Color(0xFFC0C6DA), primary)
        assertEquals(Color(0xFFC0C6DA), schemePrimary)
        assertEquals(Color(0xFFE5E2E3), schemeOnSurface)

        val light = ResolvedTheme(
            id = "mariner-light",
            name = "Mariner Light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#f8fafc",
                "on-surface" to "#0f172a",
                "primary" to "#0f766e",
                "on-primary" to "#ffffff"
            )
        )
        composeRule.runOnIdle { MarinerThemeRuntime.apply(light) }
        composeRule.waitForIdle()
        assertEquals(Color(0xFFF8FAFC), background)
        assertEquals(Color(0xFFF8FAFC), schemeBackground)
        assertEquals(Color(0xFF0F766E), primary)
        assertEquals(Color(0xFF0F766E), schemePrimary)
        assertEquals(Color(0xFF0F172A), schemeOnSurface)
        assertTrue(MarinerThemeRuntime.current.isLight)

        composeRule.runOnIdle { MarinerThemeRuntime.reset() }
        composeRule.waitForIdle()
        assertEquals(Color(0xFF131314), background)
        assertEquals(Color(0xFF131314), schemeBackground)
        assertEquals(Color(0xFFC0C6DA), primary)
        assertEquals(Color(0xFFE5E2E3), schemeOnSurface)
        assertEquals(MarinerThemeSnapshot.MarinerDark, MarinerThemeRuntime.current)
    }

    @Test
    fun `runtime applies payloads honors engine flag and caches snapshots`() {
        val custom = MarinerThemeSnapshot(
            id = "custom",
            name = "Custom",
            colorScheme = "light",
            tokens = mapOf("color-scheme" to "light", "background" to "#ffffff")
        )
        MarinerThemeRuntime.apply(custom)
        assertEquals(custom, MarinerThemeRuntime.current)
        assertEquals(custom, MarinerThemeRuntime.cachedSnapshot)
        assertEquals(custom, MarinerThemeRuntime.snapshots.value)

        val other = MarinerThemeSnapshot(
            id = "other",
            name = "Other",
            tokens = mapOf("background" to "#000000")
        )
        MarinerThemeRuntime.apply(other, cache = false)
        assertEquals(other, MarinerThemeRuntime.current)
        assertEquals(custom, MarinerThemeRuntime.cachedSnapshot)
        MarinerThemeRuntime.apply(custom, cache = false)
        assertTrue(MarinerThemeRuntime.restoreCached())

        val disabled = ThemeBootPayload(
            theme = ResolvedTheme(
                id = "paper",
                name = "Paper",
                tokens = mapOf("background" to "#faf7f2", "color-scheme" to "light")
            ),
            engineEnabled = false
        )
        MarinerThemeRuntime.apply(disabled)
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals(Color(0xFFFAF7F2), MarinerPalette.Background)
        assertNotNull(MarinerThemeRuntime.cachedSnapshot)

        MarinerThemeRuntime.reset()
        assertEquals(MarinerThemeSnapshot.MarinerDark, MarinerThemeRuntime.current)
        assertNull(MarinerThemeRuntime.cachedSnapshot)
        assertTrue(!MarinerThemeRuntime.restoreCached())
    }
}

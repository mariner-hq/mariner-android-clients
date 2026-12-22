package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorTest {
    @Test
    fun `parses hex rgb and rgba forms`() {
        val short = ThemeColor.parse("#0af")
        assertEquals(0.0, short?.red ?: -1.0, 0.0)
        assertEquals(10.0 / 15.0, short?.green ?: -1.0, 0.0)
        assertEquals(1.0, short?.blue ?: -1.0, 0.0)
        assertEquals(1.0, short?.alpha ?: -1.0, 0.0)

        val opaque = ThemeColor.parse("#112233")
        assertEquals(0x11 / 255.0, opaque?.red ?: -1.0, 0.0)
        assertEquals(0x22 / 255.0, opaque?.green ?: -1.0, 0.0)
        assertEquals(0x33 / 255.0, opaque?.blue ?: -1.0, 0.0)
        assertEquals(1.0, opaque?.alpha ?: -1.0, 0.0)

        val transparent = ThemeColor.parse("#11223380")
        assertEquals(128.0 / 255.0, transparent?.alpha ?: -1.0, 0.0)

        val rgb = ThemeColor.parse("rgb(1, 2, 3)")
        assertEquals(1.0 / 255.0, rgb?.red ?: -1.0, 0.0)
        assertEquals(2.0 / 255.0, rgb?.green ?: -1.0, 0.0)
        assertEquals(3.0 / 255.0, rgb?.blue ?: -1.0, 0.0)
        assertEquals(1.0, rgb?.alpha ?: -1.0, 0.0)

        val rgba = ThemeColor.parse("rgba(255, 0, 0, 0.5)")
        assertEquals(1.0, rgba?.red ?: -1.0, 0.0)
        assertEquals(0.0, rgba?.green ?: -1.0, 0.0)
        assertEquals(0.5, rgba?.alpha ?: -1.0, 0.0)
    }

    @Test
    fun `rejects malformed colors`() {
        listOf(
            "",
            "not-a-colour",
            "#12",
            "#12345",
            "#1234567",
            "#ggg",
            "rgb(, 0, 0)",
            "rgb(0, , 0)",
            "rgb(0, 0, )",
            "rgb(0, 0, 0,)",
            "rgba(0, 0, 0, )",
            "rgb(0, 0, 0) trailing",
            "rgb(0, 0, 0)x",
            "rgb(0, 0, 0, 1, 2)",
            "rgb(0, 0)",
            "rgb(0, 0, 0, 2)",
            "rgb(999, 0, 0)",
            "rgba(0, 0, 0, 2)",
            "rgb(NaN, 0, 0)"
        ).forEach { raw ->
            assertNull("expected null for $raw", ThemeColor.parse(raw))
        }
    }

    @Test
    fun `resolves var aliases iteratively and detects cycles`() {
        val tokens = mapOf(
            "accent" to "var(--theme-base)",
            "base" to "#123456",
            "cycle-a" to "var(--theme-cycle-b)",
            "cycle-b" to "var(--theme-cycle-a)",
            "missing" to "var(--theme-nothing)"
        )
        assertEquals(ThemeColor.parse("#123456"), ThemeColor.parse("var(--theme-accent)", tokens))
        assertNull(ThemeColor.parse("var(--theme-cycle-a)", tokens))
        assertNull(ThemeColor.parse("var(--theme-missing)", tokens))
        assertNull(ThemeColor.parse("var(--theme-unknown)", tokens))

        val depth = 2048
        val chain = LinkedHashMap<String, String>()
        for (index in 0 until depth - 1) {
            chain["node-$index"] = "var(--theme-node-${index + 1})"
        }
        chain["node-${depth - 1}"] = "#0af"
        assertEquals(1.0, ThemeColor.parse("var(--theme-node-0)", chain)?.blue)
    }

    @Test
    fun `converts to exact compose colors for quantized palette values`() {
        assertEquals(Color(0xFF14B8A6), ThemeColor.parse("#14b8a6")?.toComposeColor())
        assertEquals(Color(0xFF131314), ThemeColor.parse("#131314")?.toComposeColor())
        val translucent = ThemeColor.parse("rgba(0, 0, 0, 0.7)")?.toComposeColor()
        assertTrue((translucent?.alpha ?: 1f) < 1f)
    }

    @Test
    fun `contrast ratio follows WCAG luminance`() {
        val white = ThemeColor.parse("#ffffff")!!
        val black = ThemeColor.parse("#000000")!!
        assertEquals(21.0, white.contrastRatio(black), 0.001)
        assertEquals(1.0, white.contrastRatio(white), 0.0)
    }
}

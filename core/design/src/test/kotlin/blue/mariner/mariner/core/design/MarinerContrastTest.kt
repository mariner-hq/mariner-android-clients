package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import blue.mariner.mariner.core.api.ResolvedTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MarinerContrastTest {
    @After
    fun resetTheme() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `contrast ratio follows WCAG luminance and scores composites`() {
        val black = Color.Black
        val white = Color.White
        assertEquals(21f, MarinerContrast.contrastRatio(white, black), 0.001f)
        assertEquals(1f, MarinerContrast.contrastRatio(white, white), 0f)

        val translucent = Color(0.75f, 0.76f, 0.85f, alpha = 0.75f)
        val ratioOnBlack = MarinerContrast.compositedContrastRatio(
            foreground = white,
            background = translucent,
            backdrop = black
        )
        val manualBackground = MarinerContrast.contrastRatio(white, translucent)
        assertTrue(ratioOnBlack > manualBackground)
    }

    @Test
    fun `valid custom primary pairs are preserved verbatim`() {
        val snapshot = customTheme(
            id = "valid-dark",
            tokens = mapOf(
                "color-scheme" to "dark",
                "primary" to "#123456",
                "on-primary" to "#f8fafc"
            )
        )
        assertEquals(Color(0xFF123456), snapshot.color("primary"))
        val content = MarinerPalette.primaryActionContent(snapshot)
        assertEquals(Color(0xFFF8FAFC), content)
        assertTrue(
            MarinerContrast.compositedContrastRatio(
                foreground = content,
                background = Color(0xFF123456),
                backdrop = Color(0xFF131314)
            ) >= MarinerContrast.MIN_TEXT_CONTRAST
        )
    }

    @Test
    fun `low contrast custom dark primary falls back without mutating theme tokens`() {
        val snapshot = customTheme(
            id = "fixture-dark",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "on-primary" to "#ffffff"
            )
        )
        val content = MarinerPalette.primaryActionContent(snapshot)
        assertEquals(Color(0xFFFFFFFF), snapshot.color("on-primary"))
        assertTrue(content != Color(0xFFFFFFFF))
        for (backdrop in surfaceBackdrops(snapshot)) {
            val ratio = MarinerContrast.compositedContrastRatio(
                foreground = content,
                background = Color(0xFFC0C6DA),
                backdrop = backdrop
            )
            assertTrue("dark fallback contrast $ratio on $backdrop", ratio >= 4.5f)
        }
        MarinerThemeRuntime.apply(snapshot, cache = false)
        assertEquals(Color(0xFFFFFFFF), MarinerPalette.OnPrimary)
        assertEquals(content, MarinerPalette.PrimaryActionContent)
    }

    @Test
    fun `low contrast custom light primary picks an accessible dark foreground`() {
        val snapshot = customTheme(
            id = "fixture-light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#f8fafc",
                "primary" to "#f8fafc",
                "on-primary" to "#ffffff"
            )
        )
        val content = MarinerPalette.primaryActionContent(snapshot)
        assertTrue(MarinerContrast.contrastRatio(content, Color(0xFFF8FAFC)) >= 4.5f)
    }

    @Test
    fun `embedded dark and light valid pairs keep their semantic on-primary`() {
        assertEquals(
            Color(0xFF2A3040),
            MarinerPalette.primaryActionContent(MarinerThemeSnapshot.MarinerDark)
        )
        assertEquals(
            Color(0xFFFFFFFF),
            MarinerPalette.primaryActionContent(MarinerThemeSnapshot.MarinerLight)
        )
    }

    @Test
    fun `translucent primary container composites against semantic surface backdrops`() {
        val snapshot = customTheme(
            id = "translucent-primary",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "primary" to "rgba(192, 198, 218, 0.75)",
                "on-primary" to "#ffffff"
            )
        )
        val content = MarinerPalette.primaryActionContent(snapshot)
        val container = Color(0xC0C0C6DA)
        for (backdrop in surfaceBackdrops(snapshot)) {
            val ratio = MarinerContrast.compositedContrastRatio(
                foreground = content,
                background = container,
                backdrop = backdrop
            )
            assertTrue("translucent contrast $ratio on $backdrop", ratio >= 4.5f)
        }
    }

    @Test
    fun `every low contrast alternative falls back to a trusted black or white extreme`() {
        val dark = customTheme(
            id = "all-low-dark",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#c0c6da",
                alternative = "#b6bccb"
            )
        )
        val darkPair = MarinerPalette.primaryActionColors(dark)
        assertEquals(Color(0xFFC0C6DA), darkPair.container)
        assertEquals(Color.Black, darkPair.content)
        assertTrue(
            MarinerContrast.contrastRatio(darkPair.content, darkPair.container) >=
                MarinerContrast.MIN_TEXT_CONTRAST
        )

        val light = customTheme(
            id = "all-low-light",
            tokens = lowContrastAlternatives(
                scheme = "light",
                primary = "#0f766e",
                alternative = "#146b65"
            )
        )
        val lightPair = MarinerPalette.primaryActionColors(light)
        assertEquals(Color(0xFF0F766E), lightPair.container)
        assertEquals(Color.White, lightPair.content)
        assertTrue(
            MarinerContrast.contrastRatio(lightPair.content, lightPair.container) >=
                MarinerContrast.MIN_TEXT_CONTRAST
        )
    }

    @Test
    fun `mid grey primary chooses the legible extreme`() {
        val snapshot = customTheme(
            id = "mid-grey",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#777777",
                alternative = "#7a7a7a"
            )
        )
        val pair = MarinerPalette.primaryActionColors(snapshot)
        assertEquals(Color(0xFF777777), pair.container)
        assertEquals(Color.Black, pair.content)
        val ratio = MarinerContrast.contrastRatio(pair.content, pair.container)
        assertTrue("mid-grey contrast $ratio", ratio >= MarinerContrast.MIN_TEXT_CONTRAST)
    }

    @Test
    fun `translucent primary over bright and dark video uses the opaque action pair fallback`() {
        val snapshot = customTheme(
            id = "translucent-video",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "rgba(128, 128, 128, 0.5)",
                alternative = "rgba(128, 128, 128, 0.5)"
            )
        )
        val rawContainer = snapshot.color("primary")
        val rawContent = snapshot.color("on-primary")
        val pair = MarinerPalette.primaryActionColors(snapshot)
        assertEquals(rawContainer, snapshot.color("primary"))
        assertEquals(rawContent, snapshot.color("on-primary"))
        assertEquals(1f, pair.container.alpha, 0f)
        assertEquals(1f, pair.content.alpha, 0f)
        assertEquals(Color.White, pair.container)
        assertEquals(Color.Black, pair.content)
        for (frame in listOf(Color.White, Color.Black)) {
            val ratio = MarinerContrast.compositedContrastRatio(
                foreground = pair.content,
                background = pair.container,
                backdrop = frame
            )
            assertTrue("opaque fallback contrast $ratio over $frame", ratio >= 4.5f)
        }
    }

    @Test
    fun `valid translucent primary over bright and dark video keeps its pair`() {
        val snapshot = customTheme(
            id = "translucent-valid",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "primary" to "rgba(15, 23, 42, 0.85)",
                "on-primary" to "#ffffff"
            )
        )
        val pair = MarinerPalette.primaryActionColors(snapshot)
        assertEquals(snapshot.color("primary"), pair.container)
        assertEquals(Color(0xFFFFFFFF), pair.content)
        for (frame in listOf(Color.White, Color.Black)) {
            val ratio = MarinerContrast.compositedContrastRatio(
                foreground = pair.content,
                background = pair.container,
                backdrop = frame
            )
            assertTrue("translucent valid contrast $ratio over $frame", ratio >= 4.5f)
        }
    }

    @Test
    fun `primary action pair is resolved once per immutable snapshot`() {
        val tokens = mapOf(
            "color-scheme" to "dark",
            "background" to "#0b1622",
            "on-primary" to "#ffffff"
        )
        val snapshot = customTheme(id = "cached", tokens = tokens)
        val first = MarinerPalette.primaryActionColors(snapshot)
        val second = MarinerPalette.primaryActionColors(snapshot)
        assertSame(first, second)
        val equalSnapshot = customTheme(id = "cached-copy", tokens = tokens)
        val third = MarinerPalette.primaryActionColors(equalSnapshot)
        assertEquals(first, third)
        assertNotSame(first, third)
    }

    private fun lowContrastAlternatives(
        scheme: String,
        primary: String,
        alternative: String
    ): Map<String, String> = buildMap {
        put("color-scheme", scheme)
        put("primary", primary)
        for (token in ALTERNATIVE_TOKENS) put(token, alternative)
    }

    private fun customTheme(id: String, tokens: Map<String, String>): MarinerThemeSnapshot =
        MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))

    private fun surfaceBackdrops(snapshot: MarinerThemeSnapshot): List<Color> = listOf(
        "background",
        "surface",
        "card",
        "surface-container-lowest",
        "surface-container-low",
        "surface-container",
        "surface-container-high",
        "surface-container-highest"
    ).mapNotNull { snapshot.color(it) }

    private companion object {
        val ALTERNATIVE_TOKENS = listOf(
            "on-primary",
            "primary-foreground",
            "on-primary-fixed",
            "on-primary-fixed-variant",
            "on-primary-container",
            "on-surface",
            "on-background",
            "text-foam",
            "on-surface-variant",
            "muted-foreground",
            "on-secondary",
            "on-tertiary",
            "inverse-on-surface"
        )
    }
}

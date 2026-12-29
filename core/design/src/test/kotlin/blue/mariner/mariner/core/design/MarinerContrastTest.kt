package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
        val snapshot = customTheme("fixture-dark", darkActionTokens)
        val content = MarinerPalette.primaryActionContent(snapshot)
        assertEquals(Color(0xFFFFFFFF), snapshot.color("on-primary"))
        assertTrue(content != Color(0xFFFFFFFF))
        assertCompositeContrast(
            "dark fallback",
            content,
            Color(0xFFC0C6DA),
            surfaceBackdrops(snapshot)
        )
        MarinerThemeRuntime.apply(snapshot, cache = false)
        assertEquals(Color(0xFFFFFFFF), MarinerPalette.OnPrimary)
        assertEquals(content, MarinerPalette.PrimaryActionContent)
    }

    @Test
    fun `low contrast custom light primary picks an accessible dark foreground`() {
        val snapshot = customTheme("fixture-light", palePrimaryTokens)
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
        assertCompositeContrast("translucent", content, container, surfaceBackdrops(snapshot))
    }

    @Test
    fun `every low contrast alternative falls back to a trusted black or white extreme`() {
        val dark = customTheme("all-low-dark", lowContrastDarkTokens)
        val darkPair = MarinerPalette.primaryActionColors(dark)
        assertEquals(Color(0xFFC0C6DA), darkPair.container)
        assertEquals(Color.Black, darkPair.content)
        assertActionContrast(darkPair)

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
        assertActionContrast(lightPair)
    }

    @Test
    fun `mid grey primary chooses the legible extreme`() {
        val snapshot = customTheme("mid-grey", midGreyTokens)
        val pair = MarinerPalette.primaryActionColors(snapshot)
        assertEquals(Color(0xFF777777), pair.container)
        assertEquals(Color.Black, pair.content)
        val ratio = MarinerContrast.contrastRatio(pair.content, pair.container)
        assertTrue("mid-grey contrast $ratio", ratio >= MarinerContrast.MIN_TEXT_CONTRAST)
    }

    @Test
    fun `translucent primary over bright and dark video uses the opaque action pair fallback`() {
        val snapshot = customTheme("translucent-video", translucentPrimaryTokens)
        val rawContainer = snapshot.color("primary")
        val rawContent = snapshot.color("on-primary")
        val pair = MarinerPalette.primaryActionColors(snapshot)
        assertEquals(rawContainer, snapshot.color("primary"))
        assertEquals(rawContent, snapshot.color("on-primary"))
        assertEquals(1f, pair.container.alpha, 0f)
        assertEquals(1f, pair.content.alpha, 0f)
        assertEquals(Color.White, pair.container)
        assertEquals(Color.Black, pair.content)
        assertCompositeContrast(
            "opaque fallback",
            pair.content,
            pair.container,
            listOf(Color.White, Color.Black)
        )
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
        assertCompositeContrast(
            "translucent valid",
            pair.content,
            pair.container,
            listOf(Color.White, Color.Black)
        )
    }

    @Test
    fun `primary action pair is resolved once per immutable snapshot`() {
        assertCachedPair("cached", MarinerPalette::primaryActionColors)
    }

    @Test
    fun `port light brand action keeps the resolved brand surface and accessible foreground`() {
        val cases = listOf(
            "embedded-dark" to MarinerThemeSnapshot.MarinerDark,
            "embedded-light" to MarinerThemeSnapshot.MarinerLight,
            "production-dark" to customTheme("production-dark", darkActionTokens),
            "production-light" to customTheme("production-light", lightActionTokens),
            "custom-light-bright-brand" to customTheme(
                id = "custom-light-bright-brand",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc",
                    "port-light" to "#37d2bc",
                    "on-primary" to "#ffffff"
                )
            )
        )
        for ((name, snapshot) in cases) {
            val pair = MarinerPalette.portLightActionColors(snapshot)
            val expectedContainer = snapshot.color("port-light")
                ?: if (snapshot.isLight) {
                    snapshot.color("accent-sea-glass") ?: Color(0xFF37D2BC)
                } else {
                    Color(0xFF37D2BC)
                }
            assertEquals("$name container must preserve brand", expectedContainer, pair.container)
            assertEquals(1f, pair.container.alpha, 0f)
            val ratio = MarinerContrast.contrastRatio(pair.content, pair.container)
            assertTrue("$name contrast $ratio", ratio >= MarinerContrast.MIN_TEXT_CONTRAST)
            assertEquals(
                "global on-primary remains untouched",
                snapshot.color("on-primary"),
                if (name == "embedded-dark") Color(0xFF2A3040) else Color(0xFFFFFFFF)
            )
        }
        assertEquals(
            Color(0xFF37D2BC),
            MarinerPalette.portLightActionColors(MarinerThemeSnapshot.MarinerDark).container
        )
        assertEquals(
            Color(0xFF0B1622),
            MarinerPalette.portLightActionColors(
                customTheme("production-dark-probe", darkActionTokens)
            ).content
        )
    }

    @Test
    fun `port light brand action falls back through semantic tokens and trusted extremes`() {
        val dark = customTheme("brand-dark-low", lowBrandTokens)
        val darkPair = MarinerPalette.portLightActionColors(dark)
        assertEquals(Color(0xFF777777), darkPair.container)
        assertActionContrast(darkPair)
        assertEquals(Color.Black, darkPair.content)

        val light = customTheme("brand-light-low", brightBrandTokens)
        val lightPair = MarinerPalette.portLightActionColors(light)
        assertEquals(Color(0xFF37D2BC), lightPair.container)
        assertEquals(Color.Black, lightPair.content)
        assertActionContrast(lightPair)
    }

    @Test
    fun `translucent port light brand action preserves hue and guarantees contrast`() {
        val snapshot = customTheme(
            id = "brand-translucent",
            tokens = lowContrastAlternatives(
                scheme = "dark",
                primary = "#c0c6da",
                alternative = "#ffffff"
            ) + mapOf(
                "background" to "#0b1622",
                "port-light" to "rgba(55, 210, 188, 0.5)"
            )
        )
        val raw = snapshot.color("port-light")
        val pair = MarinerPalette.portLightActionColors(snapshot)
        assertEquals(raw, snapshot.color("port-light"))
        assertEquals(1f, pair.container.alpha, 0f)
        assertEquals(1f, pair.content.alpha, 0f)
        val ratio = MarinerContrast.contrastRatio(pair.content, pair.container)
        assertTrue("flattened brand contrast $ratio", ratio >= MarinerContrast.MIN_TEXT_CONTRAST)
        assertTrue("flattened brand keeps teal green", pair.container.green > pair.container.red)
    }

    @Test
    fun `port light brand action pair is resolved once per immutable snapshot`() {
        assertCachedPair("brand-cached", MarinerPalette::portLightActionColors)
    }

    @Test
    fun `port light foreground keeps brand on readable themes and resolves bright light brands`() {
        val productionDark = customTheme("foreground-production-dark", darkActionTokens)
        val productionLight = customTheme("foreground-production-light", lightActionTokens)
        val brightLight = customTheme("foreground-bright-light", brightBrandTokens)
        assertEquals(
            Color(0xFF37D2BC),
            MarinerPalette.portLightForeground(productionDark)
        )
        assertEquals(
            Color(0xFF115E59),
            MarinerPalette.portLightForeground(productionLight)
        )
        val bright = MarinerPalette.portLightForeground(brightLight)
        assertTrue(
            "bright light brand foreground must meet text contrast on every surface",
            surfaceBackdrops(brightLight).all { surface ->
                MarinerContrast.contrastRatio(bright, surface) >= MarinerContrast.MIN_TEXT_CONTRAST
            }
        )
        assertEquals(bright, MarinerPalette.portLightForeground(brightLight))
        val lowDark = customTheme("foreground-dark-low", lowBrandTokens)
        val low = MarinerPalette.portLightForeground(lowDark)
        assertTrue(
            "low contrast dark brand foreground must meet text contrast on every surface",
            surfaceBackdrops(lowDark).all { surface ->
                MarinerContrast.contrastRatio(low, surface) >= MarinerContrast.MIN_TEXT_CONTRAST
            }
        )
    }

    @Test
    fun `focus ring pair is high contrast light on dark dark on light and cached`() {
        val cases = listOf(
            "embedded-dark" to MarinerThemeSnapshot.MarinerDark,
            "embedded-light" to MarinerThemeSnapshot.MarinerLight,
            "production-dark" to customTheme("focus-production-dark", darkActionTokens),
            "production-light" to customTheme("focus-production-light", lightActionTokens),
            "custom-dark-low" to customTheme("focus-dark-low", lowBrandTokens),
            "custom-light-bright" to customTheme("focus-light-bright", brightBrandTokens)
        )
        for ((name, snapshot) in cases) {
            val colors = MarinerPalette.focusRingColors(snapshot)
            val separators = surfaceBackdrops(snapshot)
            for (surface in separators) {
                val ratio = MarinerContrast.contrastRatio(colors.ring, surface)
                assertTrue("$name ring contrast $ratio on $surface", ratio >= 4.5f)
            }
            val ringSeparator = MarinerContrast.contrastRatio(colors.ring, colors.separator)
            assertTrue("$name ring separator contrast $ringSeparator", ringSeparator >= 4.5f)
            if (snapshot.isLight) {
                assertTrue(
                    "$name light scheme uses a dark ring over a light separator",
                    colors.ring.luminance() < colors.separator.luminance()
                )
            } else {
                assertTrue(
                    "$name dark scheme uses a light ring over a dark separator",
                    colors.ring.luminance() > colors.separator.luminance()
                )
            }
            val container = MarinerPalette.portLightActionColors(snapshot).container
            val separation = MarinerContrast.contrastRatio(colors.separator, container)
            assertTrue("$name separator fill separation $separation", separation >= 1.5f)
            assertSame(colors, snapshot.resolvedFocusRingColors)
            val equalSnapshot = customTheme(
                id = "${snapshot.id}-copy",
                tokens = snapshot.tokens.filterKeys { it != "color-scheme" } +
                    ("color-scheme" to snapshot.colorScheme)
            )
            assertEquals(colors, equalSnapshot.resolvedFocusRingColors)
            assertNotSame(colors, equalSnapshot.resolvedFocusRingColors)
        }
    }

    @Test
    fun `accessible content for improves low contrast muted and secondary content`() {
        val snapshot = customTheme(
            id = "muted-low",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b1622",
                "surface-container-high" to "#2a2a2b",
                "text-muted" to "#2b2b2c",
                "text-foam" to "#2b2b2c"
            )
        )
        MarinerThemeRuntime.apply(snapshot, cache = false)
        val muted = MarinerPalette.accessibleContentFor(
            container = MarinerPalette.SurfaceContainerHigh,
            preferred = MarinerPalette.TextMuted,
            backdrops = listOf(MarinerPalette.Background)
        )
        assertTrue(
            MarinerContrast.contrastRatio(muted, MarinerPalette.SurfaceContainerHigh) >=
                MarinerContrast.MIN_TEXT_CONTRAST
        )
        val secondaryContainer = MarinerPalette.SurfaceContainerHigh.copy(alpha = 0.82f)
        val secondary = MarinerPalette.accessibleContentFor(
            container = secondaryContainer,
            preferred = MarinerPalette.TextFoam,
            backdrops = listOf(MarinerPalette.Background)
        )
        assertTrue(
            MarinerContrast.compositedContrastRatio(
                foreground = secondary,
                background = secondaryContainer,
                backdrop = MarinerPalette.Background
            ) >= MarinerContrast.MIN_TEXT_CONTRAST
        )
    }

    private fun assertActionContrast(pair: PrimaryActionColors) {
        val ratio = MarinerContrast.contrastRatio(pair.content, pair.container)
        assertTrue("$pair contrast $ratio", ratio >= MarinerContrast.MIN_TEXT_CONTRAST)
    }

    private fun assertCachedPair(
        id: String,
        resolve: (MarinerThemeSnapshot) -> PrimaryActionColors
    ) {
        val snapshot = customTheme(id, darkActionTokens)
        val first = resolve(snapshot)
        assertSame(first, resolve(snapshot))
        val copy = resolve(customTheme("$id-copy", darkActionTokens))
        assertEquals(first, copy)
        assertNotSame(first, copy)
    }

    private fun assertCompositeContrast(
        label: String,
        content: Color,
        container: Color,
        backdrops: List<Color>
    ) {
        for (backdrop in backdrops) {
            val ratio = MarinerContrast.compositedContrastRatio(content, container, backdrop)
            assertTrue("$label contrast $ratio on $backdrop", ratio >= 4.5f)
        }
    }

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

    private val lowBrandTokens = midGreyTokens + ("port-light" to "#777777")
    private val brightBrandTokens = lowContrastAlternatives("light", "#f8fafc", "#f8fafc") +
        mapOf("background" to "#f8fafc", "port-light" to "#37d2bc")
}

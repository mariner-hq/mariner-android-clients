package blue.mariner.mariner.core.design

import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeCapabilities
import blue.mariner.mariner.core.api.ThemeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarinerThemeSnapshotTest {
    @Test
    fun `default snapshot resolves every embedded mariner dark palette token`() {
        val snapshot = MarinerThemeSnapshot.MarinerDark
        assertEquals("mariner-dark", snapshot.id)
        assertEquals("dark", snapshot.colorScheme)
        assertFalse(snapshot.isLight)
        for ((key, value) in MarinerThemeSnapshot.defaultTokens) {
            if (key == "color-scheme") continue
            assertEquals("token $key", value, snapshot.tokenValue(key))
        }
        assertTrue(snapshot.showRatingText)
        assertEquals(ThemeLayout(), snapshot.layout)
        assertEquals(ThemeCapabilities(), snapshot.capabilities)
        assertEquals(
            MarinerThemeSnapshot.defaultTokens.keys,
            MarinerThemeSnapshot.lightTokens.keys
        )
    }

    @Test
    fun `snapshot resolves inherit fallbacks and aliases`() {
        val resolved = ResolvedTheme(
            id = "custom",
            name = "Custom",
            tokens = mapOf(
                "background" to "#112233",
                "accent-sea-glass" to "#0af",
                "on-primary" to "rgba(255, 0, 0, 0.5)",
                "color-scheme" to "dark",
                "focus-color" to "var(--theme-accent-sea-glass)"
            )
        )
        val snapshot = MarinerThemeSnapshot.from(resolved)

        assertEquals("custom", snapshot.id)
        assertEquals("dark", snapshot.colorScheme)
        assertEquals("#112233", snapshot.tokens["background"])
        assertEquals("#0af", snapshot.tokens["accent-sea-glass"])
        assertEquals("#0af", snapshot.tokens["focus-color"])
        assertEquals(
            MarinerThemeSnapshot.defaultTokens["text-foam"],
            snapshot.tokens["text-foam"]
        )
        assertEquals(0.0, snapshot.themeColor("accent-sea-glass")?.red ?: -1.0, 0.0)
        assertEquals(10.0 / 15.0, snapshot.themeColor("accent-sea-glass")?.green ?: -1.0, 0.0)
        assertEquals(0.5, snapshot.themeColor("on-primary")?.alpha ?: -1.0, 0.0)
    }

    @Test
    fun `long alias chains resolve iteratively with per-key cycle fallback`() {
        val depth = 2048
        val tokens = LinkedHashMap<String, String>()
        tokens["color-scheme"] = "light"
        tokens["accent-sea-glass"] = "var(--theme-alias-0)"
        for (index in 0 until depth - 1) {
            tokens["alias-$index"] = "var(--theme-alias-${index + 1})"
        }
        tokens["alias-${depth - 1}"] = "#123456"
        val snapshot = MarinerThemeSnapshot(
            id = "long-chain",
            name = "Long Chain",
            tokens = tokens
        )
        assertEquals("#123456", snapshot.tokens["accent-sea-glass"])
        assertEquals("#123456", snapshot.tokens["alias-0"])
        assertEquals("#123456", snapshot.tokens["alias-${depth - 1}"])

        val cycleTokens = LinkedHashMap<String, String>()
        cycleTokens["color-scheme"] = "light"
        cycleTokens["text-foam"] = "var(--theme-text-muted)"
        cycleTokens["text-muted"] = "var(--theme-text-foam)"
        cycleTokens["accent-sea-glass"] = "var(--theme-text-foam)"
        for (index in 0 until depth) {
            cycleTokens["cycle-$index"] = "var(--theme-cycle-${(index + 1) % depth})"
        }
        val cyclic = MarinerThemeSnapshot(
            id = "long-cycle",
            name = "Long Cycle",
            tokens = cycleTokens
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-foam"],
            cyclic.tokens["text-foam"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-muted"],
            cyclic.tokens["text-muted"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-foam"],
            cyclic.tokens["accent-sea-glass"]
        )
        assertNull(cyclic.tokens["cycle-0"])
    }

    @Test
    fun `sign-in prompt muted token meets contrast on field surface in dark and light themes`() {
        val snapshots = listOf(
            MarinerThemeSnapshot.MarinerDark,
            MarinerThemeSnapshot.MarinerLight
        )
        for (snapshot in snapshots) {
            val ratio = snapshot.contrastRatio("text-muted", "surface-container-low") ?: 0.0
            assertTrue(
                "${snapshot.id} prompt contrast $ratio should be at least 4.5",
                ratio >= 4.5
            )
        }
    }

    @Test
    fun `incomplete light themes fall back to light baseline with readable contrast`() {
        val layout = ThemeLayout(
            nav = "rail",
            navSet = "simple",
            targets = "large",
            density = "compact",
            content = "boxed",
            hero = "simple",
            cards = "landscape",
            motion = "reduced",
            chrome = "flat",
            focus = "bold",
            typeScale = "large"
        )
        val resolved = ResolvedTheme(
            id = "custom-light",
            name = "Custom Light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#ffffff",
                "accent-sea-glass" to "#0f766e"
            ),
            layout = layout,
            capabilities = ThemeCapabilities(showRatingText = false)
        )
        val snapshot = MarinerThemeSnapshot.from(resolved)

        assertEquals("custom-light", snapshot.id)
        assertEquals("light", snapshot.colorScheme)
        assertTrue(snapshot.isLight)
        assertEquals(layout, snapshot.layout)
        assertFalse(snapshot.capabilities.showRatingText)
        assertEquals("#ffffff", snapshot.tokens["background"])
        assertEquals("#0f766e", snapshot.tokens["accent-sea-glass"])
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-foam"],
            snapshot.tokens["text-foam"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["on-surface"],
            snapshot.tokens["on-surface"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["on-primary"],
            snapshot.tokens["on-primary"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["surface-container"],
            snapshot.tokens["surface-container"]
        )
        assertTrue((snapshot.contrastRatio("text-foam", "background") ?: 0.0) >= 4.5)
        assertTrue(
            (snapshot.contrastRatio("text-muted", "surface-container") ?: 0.0) >= 4.5
        )
        assertTrue(
            (snapshot.contrastRatio("accent-sea-glass", "on-primary") ?: 0.0) >= 4.5
        )
    }

    @Test
    fun `malformed cyclic and missing tokens fall back safely`() {
        val malformed = ResolvedTheme(
            id = "broken-light",
            name = "Broken Light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "not-a-colour",
                "text-foam" to "rgb(999, 0, 0)",
                "text-muted" to "rgba(0, 0, 0, 2)",
                "surface-container" to "rgb(1, 2, 3) trailing",
                "accent-sea-glass" to "var(--theme-missing)",
                "outline" to "var(--theme-accent-sea-glass)",
                "outline-variant" to "var(--theme-outline)"
            )
        )
        val snapshot = MarinerThemeSnapshot.from(malformed)
        assertEquals("light", snapshot.colorScheme)
        assertEquals(
            MarinerThemeSnapshot.lightTokens["background"],
            snapshot.tokens["background"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-foam"],
            snapshot.tokens["text-foam"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["text-muted"],
            snapshot.tokens["text-muted"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["surface-container"],
            snapshot.tokens["surface-container"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["accent-sea-glass"],
            snapshot.tokens["accent-sea-glass"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["accent-sea-glass"],
            snapshot.tokens["outline"]
        )
        assertEquals(
            MarinerThemeSnapshot.lightTokens["accent-sea-glass"],
            snapshot.tokens["outline-variant"]
        )
        assertTrue((snapshot.contrastRatio("text-foam", "background") ?: 0.0) >= 4.5)

        val unknownScheme = MarinerThemeSnapshot(
            id = "unknown",
            name = "Unknown",
            colorScheme = "neon",
            tokens = mapOf("color-scheme" to "neon")
        )
        assertEquals("dark", unknownScheme.colorScheme)
        assertEquals(
            MarinerThemeSnapshot.defaultTokens["background"],
            unknownScheme.tokens["background"]
        )
    }

    @Test
    fun `layout roles and capabilities are parsed exposed and preserved`() {
        val layout = ThemeLayout(
            nav = "tiles",
            navSet = "kid",
            targets = "large",
            density = "spacious",
            content = "boxed",
            hero = "none",
            cards = "landscape",
            motion = "reduced",
            chrome = "flat",
            focus = "bold",
            typeScale = "large"
        )
        val snapshot = MarinerThemeSnapshot.from(
            ResolvedTheme(
                id = "layout-probe",
                name = "Layout Probe",
                layout = layout,
                capabilities = ThemeCapabilities(showRatingText = false)
            )
        )
        assertEquals("tiles", snapshot.layout.nav)
        assertEquals("kid", snapshot.layout.navSet)
        assertEquals("large", snapshot.layout.targets)
        assertEquals("spacious", snapshot.layout.density)
        assertEquals("boxed", snapshot.layout.content)
        assertEquals("none", snapshot.layout.hero)
        assertEquals("landscape", snapshot.layout.cards)
        assertEquals("reduced", snapshot.layout.motion)
        assertEquals("flat", snapshot.layout.chrome)
        assertEquals("bold", snapshot.layout.focus)
        assertEquals("large", snapshot.layout.typeScale)
        assertFalse(snapshot.capabilities.showRatingText)
        assertFalse(snapshot.showRatingText)
    }
}

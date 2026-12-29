package blue.mariner.mariner.core.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import blue.mariner.mariner.core.api.ResolvedTheme
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarinerThemeColorSchemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var captured: ColorScheme? = null

    @Before
    fun renderScheme() {
        composeRule.setMarinerContent {
            captured = MaterialTheme.colorScheme
            Text("scheme probe")
        }
    }

    private fun applyTheme(snapshot: MarinerThemeSnapshot): ColorScheme {
        composeRule.runOnIdle { MarinerThemeRuntime.apply(snapshot) }
        composeRule.waitForIdle()
        return checkNotNull(captured)
    }

    @After
    fun resetRuntime() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `mariner light maps every material role from server tokens`() {
        val scheme = applyTheme(MarinerThemeSnapshot.MarinerLight)

        assertEquals(Color(0xFFF8FAFC), scheme.surface)
        assertEquals(Color(0xFF0F172A), scheme.onBackground)
        assertEquals(Color(0xFF0F766E), scheme.surfaceTint)
        assertEquals(Color(0xFF5EEAD4), scheme.inversePrimary)
        assertEquals(Color(0xFF0F172A), scheme.inverseSurface)
        assertEquals(Color(0xFFF8FAFC), scheme.inverseOnSurface)
        assertEquals(Color(0xFFCCFBF1), scheme.primaryFixed)
        assertEquals(Color(0xFF99F6E4), scheme.primaryFixedDim)
        assertEquals(Color(0xFF042F2E), scheme.onPrimaryFixed)
        assertEquals(Color(0xFF115E59), scheme.onPrimaryFixedVariant)
        assertEquals(Color(0xFFE0F2FE), scheme.secondaryFixed)
        assertEquals(Color(0xFFBAE6FD), scheme.secondaryFixedDim)
        assertEquals(Color(0xFF082F49), scheme.onSecondaryFixed)
        assertEquals(Color(0xFF075985), scheme.onSecondaryFixedVariant)
        assertEquals(Color(0xFFEDE9FE), scheme.tertiaryFixed)
        assertEquals(Color(0xFFDDD6FE), scheme.tertiaryFixedDim)
        assertEquals(Color(0xFF2E1065), scheme.onTertiaryFixed)
        assertEquals(Color(0xFF5B21B6), scheme.onTertiaryFixedVariant)
        assertEquals(Color(0xFFCCFBF1), scheme.primaryContainer)
        assertEquals(Color(0xFF134E4A), scheme.onPrimaryContainer)
        assertEquals(Color(0xFFE0F2FE), scheme.secondaryContainer)
        assertEquals(Color(0xFF075985), scheme.onSecondaryContainer)
        assertEquals(Color(0xFFEDE9FE), scheme.tertiaryContainer)
        assertEquals(Color(0xFF4C1D95), scheme.onTertiaryContainer)
        assertEquals(Color(0xFFFFFFFF), scheme.surfaceBright)
        assertEquals(Color(0xFFE2E8F0), scheme.surfaceDim)
        assertEquals(Color(0xFFF1F5F9), scheme.surfaceContainer)
        assertEquals(Color(0xFFE2E8F0), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFFCBD5E1), scheme.surfaceContainerHighest)
        assertEquals(Color(0xFFF8FAFC), scheme.surfaceContainerLow)
        assertEquals(Color(0xFFFFFFFF), scheme.surfaceContainerLowest)
        assertEquals(Color(0xFF64748B), scheme.outline)
        assertEquals(Color(0xFFCBD5E1), scheme.outlineVariant)
        assertEquals(Color(0xFFB91C1C), scheme.error)
        assertEquals(Color(0xFFFFFFFF), scheme.onError)
        assertEquals(Color(0xFFFEE2E2), scheme.errorContainer)
        assertEquals(Color(0xFF7F1D1D), scheme.onErrorContainer)

        assertTextContrast(scheme.onBackground, scheme.background)
        assertTextContrast(scheme.onSurface, scheme.surface)
        assertTextContrast(scheme.onPrimary, scheme.primary)
        assertTextContrast(scheme.onPrimaryFixed, scheme.primaryFixed)
        assertTextContrast(scheme.onSecondaryFixed, scheme.secondaryFixed)
        assertTextContrast(scheme.onTertiaryFixed, scheme.tertiaryFixed)
        assertTextContrast(scheme.inverseOnSurface, scheme.inverseSurface)
        assertTextContrast(scheme.onErrorContainer, scheme.errorContainer)
    }

    @Test
    fun `custom light and dark snapshots map tokens and safe baseline fallbacks`() {
        val light = ResolvedTheme(
            id = "custom-light",
            name = "Custom Light",
            tokens = mapOf(
                "color-scheme" to "light",
                "background" to "#fafafa",
                "surface" to "#f0f0f0",
                "on-background" to "#111111",
                "on-surface" to "#151515",
                "primary" to "#0f5e56",
                "on-primary" to "#ffffff",
                "surface-tint" to "#0f5e56",
                "inverse-primary" to "#7de0d2",
                "inverse-surface" to "#151515",
                "inverse-on-surface" to "#fafafa",
                "primary-fixed" to "#c8f5ee",
                "on-primary-fixed" to "#00201c",
                "secondary" to "#1d4ed8",
                "secondary-fixed" to "#dbeafe",
                "on-secondary-fixed" to "#0b1f5c",
                "tertiary" to "#7c2d12",
                "tertiary-fixed" to "#ffedd5",
                "on-tertiary-fixed" to "#431407",
                "error" to "#b91c1c",
                "on-error" to "#ffffff",
                "error-container" to "#fee2e2",
                "on-error-container" to "#7f1d1d"
            )
        )
        val lightScheme = applyTheme(MarinerThemeSnapshot.from(light))
        assertEquals(Color(0xFFFAFAFA), lightScheme.background)
        assertEquals(Color(0xFFF0F0F0), lightScheme.surface)
        assertEquals(Color(0xFF111111), lightScheme.onBackground)
        assertEquals(Color(0xFF0F5E56), lightScheme.surfaceTint)
        assertEquals(Color(0xFF7DE0D2), lightScheme.inversePrimary)
        assertEquals(Color(0xFF151515), lightScheme.inverseSurface)
        assertEquals(Color(0xFFFAFAFA), lightScheme.inverseOnSurface)
        assertEquals(Color(0xFFC8F5EE), lightScheme.primaryFixed)
        assertEquals(Color(0xFF00201C), lightScheme.onPrimaryFixed)
        assertEquals(Color(0xFFDBEAFE), lightScheme.secondaryFixed)
        assertEquals(Color(0xFF0B1F5C), lightScheme.onSecondaryFixed)
        assertEquals(Color(0xFFFFEDD5), lightScheme.tertiaryFixed)
        assertEquals(Color(0xFF431407), lightScheme.onTertiaryFixed)
        assertTextContrast(lightScheme.onBackground, lightScheme.surface)
        assertTextContrast(lightScheme.onPrimaryFixed, lightScheme.primaryFixed)
        assertTextContrast(lightScheme.inverseOnSurface, lightScheme.inverseSurface)

        val dark = ResolvedTheme(
            id = "custom-dark",
            name = "Custom Dark",
            tokens = mapOf(
                "color-scheme" to "dark",
                "background" to "#0b0b0c",
                "surface" to "#141416",
                "on-background" to "#f2f2f3",
                "on-surface" to "#fafafa",
                "primary" to "#8bd8cf",
                "on-primary" to "#003731",
                "surface-tint" to "#8bd8cf",
                "inverse-primary" to "#0f6b61",
                "inverse-surface" to "#f2f2f3",
                "inverse-on-surface" to "#0b0b0c",
                "primary-fixed" to "#b8f0e9",
                "on-primary-fixed" to "#00201c",
                "secondary" to "#a5c8ff",
                "secondary-fixed" to "#d7e3ff",
                "on-secondary-fixed" to "#001a41",
                "tertiary" to "#ffb59b",
                "tertiary-fixed" to "#ffdbce",
                "on-tertiary-fixed" to "#3a0b00",
                "error" to "#ffb4ab",
                "on-error" to "#690005",
                "error-container" to "#93000a",
                "on-error-container" to "#ffdad6"
            )
        )
        val darkScheme = applyTheme(MarinerThemeSnapshot.from(dark))
        assertEquals(Color(0xFF0B0B0C), darkScheme.background)
        assertEquals(Color(0xFF141416), darkScheme.surface)
        assertEquals(Color(0xFFF2F2F3), darkScheme.onBackground)
        assertEquals(Color(0xFF8BD8CF), darkScheme.surfaceTint)
        assertEquals(Color(0xFF0F6B61), darkScheme.inversePrimary)
        assertEquals(Color(0xFFF2F2F3), darkScheme.inverseSurface)
        assertEquals(Color(0xFF0B0B0C), darkScheme.inverseOnSurface)
        assertEquals(Color(0xFFB8F0E9), darkScheme.primaryFixed)
        assertEquals(Color(0xFF00201C), darkScheme.onPrimaryFixed)
        assertEquals(Color(0xFFD7E3FF), darkScheme.secondaryFixed)
        assertEquals(Color(0xFF001A41), darkScheme.onSecondaryFixed)
        assertEquals(Color(0xFFFFDBCE), darkScheme.tertiaryFixed)
        assertEquals(Color(0xFF3A0B00), darkScheme.onTertiaryFixed)
        assertTextContrast(darkScheme.onBackground, darkScheme.surface)
        assertTextContrast(darkScheme.onPrimaryFixed, darkScheme.primaryFixed)
        assertTextContrast(darkScheme.inverseOnSurface, darkScheme.inverseSurface)
    }

    // Independent of the production contrast calculation.
    private fun assertTextContrast(first: Color, second: Color) {
        fun luminance(color: Color): Double {
            fun channel(component: Float): Double {
                val value = component.toDouble().coerceIn(0.0, 1.0)
                return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            return channel(color.red) * 0.2126 +
                channel(color.green) * 0.7152 +
                channel(color.blue) * 0.0722
        }
        val a = luminance(first)
        val b = luminance(second)
        val ratio = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
        assertTrue("$first over $second contrast $ratio", ratio >= 4.5)
    }
}

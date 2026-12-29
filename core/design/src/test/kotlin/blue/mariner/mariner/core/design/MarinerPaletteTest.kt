package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class MarinerPaletteTest {
    @After
    fun resetTheme() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `default palette matches mariner dark tokens`() {
        assertEquals(Color(0xFF131314), MarinerPalette.Background)
        assertEquals(Color(0xFF0E0E0F), MarinerPalette.SurfaceContainerLowest)
        assertEquals(Color(0xFF1B1B1D), MarinerPalette.SurfaceContainerLow)
        assertEquals(Color(0xFF201F21), MarinerPalette.SurfaceContainer)
        assertEquals(Color(0xFF2A2A2B), MarinerPalette.SurfaceContainerHigh)
        assertEquals(Color(0xFF353436), MarinerPalette.SurfaceContainerHighest)
        assertEquals(Color(0xFF353436), MarinerPalette.SurfaceVariant)
        assertEquals(Color(0xFFC0C6DA), MarinerPalette.Primary)
        assertEquals(Color(0xFF0B1220), MarinerPalette.PrimaryContainer)
        assertEquals(Color(0xFF1A2235), MarinerPalette.MaritimeInner)
        assertEquals(Color(0xFF0B1220), MarinerPalette.MaritimeOuter)
        assertEquals(Color(0xFFE5E2E3), MarinerPalette.OnSurface)
        assertEquals(Color(0xFFC6C6CC), MarinerPalette.OnSurfaceVariant)
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.TextFoam)
        assertEquals(Color(0xFF94A3B8), MarinerPalette.TextMuted)
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.OnMedia)
        assertEquals(Color(0xB3000000), MarinerPalette.OverlayScrim)
        assertEquals(Color(0xFF14B8A6), MarinerPalette.Accent)
        assertEquals(Color(0xFF2A3040), MarinerPalette.OnPrimary)
        assertEquals(Color(0xFF909096), MarinerPalette.Outline)
        assertEquals(Color(0xFF45474C), MarinerPalette.OutlineVariant)
        assertEquals(Color(0xFFFFB4AB), MarinerPalette.Error)
        assertEquals(Color(0xFFFBBF24), MarinerPalette.Warning)
        assertEquals(Color(0xFF37D2BC), MarinerPalette.PortLight)
        assertEquals(Color(0xFF37D2BC), MarinerPalette.PortLightForeground)
        assertEquals(Color(0xFFC9FFF3), MarinerPalette.PortLightGlow)
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.FocusRing)
        assertEquals(Color(0xFF131314), MarinerPalette.FocusRingSeparator)
    }

    @Test
    fun `light snapshot maps palette semantics including readable port light accent`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight)

        assertEquals(Color(0xFFF8FAFC), MarinerPalette.Background)
        assertEquals(Color(0xFF0F172A), MarinerPalette.OnSurface)
        assertEquals(Color(0xFF0F766E), MarinerPalette.Primary)
        assertEquals(Color(0xFF115E59), MarinerPalette.Accent)
        assertEquals(Color(0xFF115E59), MarinerPalette.PortLight)
        assertEquals(Color(0xFF115E59), MarinerPalette.PortLightForeground)
        assertEquals(Color(0xFFCCFBF1), MarinerPalette.PortLightGlow)
        assertEquals(Color(0xFF0F172A), MarinerPalette.FocusRing)
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.FocusRingSeparator)
    }

    @Test
    fun `backgroundFor resolves an explicit snapshot without changing runtime`() {
        MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight)

        assertEquals(
            Color(0xFF131314),
            MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerDark)
        )
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.Background)
    }
}

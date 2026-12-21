package blue.mariner.mariner.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class MarinerPaletteTest {
    @Test
    fun `default palette matches mariner dark tokens`() {
        assertEquals(Color(0xFF131314), MarinerPalette.Background)
        assertEquals(Color(0xFF14B8A6), MarinerPalette.Accent)
        assertEquals(Color(0xFFF8FAFC), MarinerPalette.TextFoam)
        assertEquals(Color(0xFF37D2BC), MarinerPalette.PortLight)
        assertEquals(Color(0xFFC9FFF3), MarinerPalette.PortLightGlow)
    }
}

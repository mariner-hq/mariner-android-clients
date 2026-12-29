package blue.mariner.mariner

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBarIconContrastTest {
    @Test
    fun `picks dark icons when black has higher wcag contrast than white`() {
        assertTrue(shouldUseDarkSystemBarIcons(Color(0xFFFFFFFF)))
        assertTrue(shouldUseDarkSystemBarIcons(Color(0xFF999999)))
        assertTrue(shouldUseDarkSystemBarIcons(Color(0xFF767676)))
    }

    @Test
    fun `picks light icons below the wcag contrast crossover`() {
        assertFalse(shouldUseDarkSystemBarIcons(Color(0xFF000000)))
        assertFalse(shouldUseDarkSystemBarIcons(Color(0xFF757575)))
        assertFalse(shouldUseDarkSystemBarIcons(Color(0xFF131314)))
    }
}

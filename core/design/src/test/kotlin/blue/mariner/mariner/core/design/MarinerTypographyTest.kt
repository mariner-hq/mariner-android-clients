package blue.mariner.mariner.core.design

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarinerTypographyTest {
    @Test
    fun `semantic typography tokens use the Mariner scale`() {
        assertEquals(40.sp, MarinerTypography.displayLarge.fontSize)
        assertEquals(32.sp, MarinerTypography.headlineLarge.fontSize)
        assertEquals(24.sp, MarinerTypography.headlineMedium.fontSize)
        assertEquals(16.sp, MarinerTypography.bodyLarge.fontSize)
        assertEquals(14.sp, MarinerTypography.bodyMedium.fontSize)
    }

    @Test
    fun `spacing and radius tokens cover accessible touch targets`() {
        assertTrue(MarinerSpacing.minTouchTarget >= 48.dp)
        assertTrue(MarinerSpacing.lg > MarinerSpacing.sm)
        assertTrue(MarinerRadius.large > MarinerRadius.small)
    }
}

package blue.mariner.mariner.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControlsVisibilityTest {
    @Test
    fun `ready playing controls hide at idle deadline and not before`() {
        var now = 1_000L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )

        now = 3_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 4_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `progress eligibility updates do not reset the idle deadline`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )

        now = 1_500L
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 2_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `interaction reveals hidden controls and restarts the timer`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        now = 4_500L
        controls.onInteraction()
        assertTrue(controls.visible)
        now = 7_499L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 7_500L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `rapid interactions keep extending the hide deadline`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        repeat(6) {
            now += 1_000L
            controls.onInteraction()
            now += 2_999L
            controls.onIdleTimeout()
            assertTrue(controls.visible)
        }
        now += 1L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `ineligible playback stays visible and reveals a hidden surface`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        controls.update(
            eligible = false,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        assertTrue(controls.visible)
        now = 60_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
    }

    @Test
    fun `steady fallback hides after the readable notice timeout`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = true
        )

        now = 3_000L
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = true
        )
        now = 5_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 6_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `entering fallback reveals hidden controls for the readable interval`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        now = 4_000L
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = true
        )
        assertTrue(controls.visible)
        now = 9_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 10_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `touch exploration prevents auto hide and reveals hidden controls immediately`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        now = 5_000L
        controls.update(
            eligible = true,
            touchExplorationEnabled = true,
            fallbackNotice = false
        )
        assertTrue(controls.visible)
        assertFalse(controls.canAutoHide)
        now = 60_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 62_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 63_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `background suspends idle and foreground restarts the full interval`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )

        controls.setForeground(false)
        now = 30_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        assertFalse(controls.canAutoHide)

        controls.setForeground(true)
        now = 32_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 33_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `supplied recommended timeout controls hide deadline`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false,
            timeoutMs = 7_000L
        )

        now = 6_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 7_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `infinite recommended timeout never overflows or auto hides`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false,
            timeoutMs = Long.MAX_VALUE
        )

        assertEquals(Long.MAX_VALUE, controls.remainingIdleMs())
        assertFalse(controls.canAutoHide)
        now = 60_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
    }

    @Test
    fun `hold suspends idle until last hold releases then restarts full idle interval`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )

        controls.hold("touch")
        now = 10_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        assertFalse(controls.canAutoHide)

        controls.hold("scroll")
        now = 12_000L
        controls.release("touch")
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        assertFalse(controls.canAutoHide)

        now = 15_000L
        controls.release("scroll")
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 17_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        now = 18_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `holding hidden controls reveals them and releasing keeps the timer running`() {
        var now = 0L
        val controls = PlaybackControlsVisibility(clockMs = { now })
        controls.update(
            eligible = true,
            touchExplorationEnabled = false,
            fallbackNotice = false
        )
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        now = 4_000L
        controls.hold("keyboard")
        assertTrue(controls.visible)
        now = 20_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)

        controls.release("keyboard")
        now = 22_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 23_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }
}

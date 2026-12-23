package blue.mariner.mariner.tv

import blue.mariner.mariner.tv.playback.TvPlaybackControlsHolder
import blue.mariner.mariner.tv.playback.TvPlaybackControlsTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPlaybackControlsStateTest {
    @Test
    fun `ready playing controls hide at idle deadline and not before`() {
        var now = 1_000L
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)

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
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)

        now = 1_500L
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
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
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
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
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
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
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
        now = 3_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)

        controls.updateEligibility(eligible = false, touchExplorationEnabled = false)
        assertTrue(controls.visible)
        now = 60_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
    }

    @Test
    fun `accessibility touch exploration uses the extended idle timeout`() {
        var now = 0L
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = true)

        now = 3_000L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 9_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 10_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `changing touch exploration reschedules without resetting activity time`() {
        var now = 0L
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
        now = 2_000L
        controls.updateEligibility(eligible = true, touchExplorationEnabled = true)
        now = 9_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now = 10_000L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `repeated reveal and hide cycles each use a fresh deadline`() {
        var now = 0L
        val controls = TvPlaybackControlsHolder(clockMs = { now })
        controls.updateEligibility(eligible = true, touchExplorationEnabled = false)
        repeat(3) {
            now += 3_000L
            controls.onIdleTimeout()
            assertFalse(controls.visible)
            now += 500L
            controls.onInteraction()
            assertTrue(controls.visible)
        }
        now += 2_999L
        controls.onIdleTimeout()
        assertTrue(controls.visible)
        now += 1L
        controls.onIdleTimeout()
        assertFalse(controls.visible)
    }

    @Test
    fun `timer reports remaining time and timeout per accessibility mode`() {
        val timer = TvPlaybackControlsTimer(3_000L, 10_000L)
        assertEquals(3_000L, timer.timeoutMs(touchExploration = false))
        assertEquals(10_000L, timer.timeoutMs(touchExploration = true))
        assertEquals(1_000L, timer.remainingMs(2_000L, 0L, touchExploration = false))
        assertEquals(0L, timer.remainingMs(4_000L, 0L, touchExploration = false))
        assertFalse(timer.shouldHide(999L, 0L, touchExploration = true))
        assertTrue(timer.shouldHide(10_000L, 0L, touchExploration = true))
    }
}

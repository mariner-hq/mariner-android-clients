package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProgressPolicyTest {
    @Test
    fun `zero floor needs movement or an explicit seek on each play`() {
        val profile = PlaybackProfile(0, 95)
        val policy = PlaybackProgressPolicy()
        for (trigger in listOf(PlaybackProgressTrigger.Periodic, PlaybackProgressTrigger.Final)) {
            policy.reset()
            assertEquals(
                PlaybackProgressSkipReason.NoProgressYet,
                skip(policy.decide(0.0, 100.0, trigger, profile))
            )
            val first = save(policy.decide(0.001, 100.0, trigger, profile))
            policy.onSaveSucceeded(first)
            val seek = save(policy.decide(0.0, 100.0, PlaybackProgressTrigger.Seek, profile))
            policy.onSaveSucceeded(seek)
        }
    }

    @Test
    fun `viewer boundaries are inclusive for every trigger and changes preserve throttling`() {
        val profile = PlaybackProfile(25, 75)
        val policy = PlaybackProgressPolicy()
        for (trigger in PlaybackProgressTrigger.entries) {
            assertEquals(
                PlaybackProgressSkipReason.BelowIgnoreFloor,
                skip(policy.decide(24.999, 100.0, trigger, profile))
            )
            assertFalse(save(policy.decide(25.0, 100.0, trigger, profile)).completesPlayback)
            assertTrue(save(policy.decide(75.0, 100.0, trigger, profile)).completesPlayback)
        }
        policy.onSaveSucceeded(save(policy.decide(74.0, 100.0)))
        val crossing = save(policy.decide(75.0, 100.0, profile = profile))
        assertTrue(crossing.completesPlayback)
        policy.onSaveSucceeded(crossing, completed = false)
        assertEquals(
            PlaybackProgressSkipReason.BelowMinimumInterval,
            skip(policy.decide(76.0, 100.0, profile = profile))
        )
        val late = PlaybackProfile(0, 99)
        assertFalse(save(policy.decide(0.0, 100.0, profile = late)).completesPlayback)
        policy.onSaveSucceeded(save(policy.decide(94.0, 100.0, profile = late)))
        assertEquals(
            PlaybackProgressSkipReason.BelowMinimumInterval,
            skip(policy.decide(95.0, 100.0, profile = late))
        )
        assertTrue(save(policy.decide(99.0, 100.0, profile = late)).completesPlayback)
    }

    private fun save(decision: PlaybackProgressDecision): PlaybackProgressDecision.Save {
        assertTrue("expected Save but was $decision", decision is PlaybackProgressDecision.Save)
        return decision as PlaybackProgressDecision.Save
    }

    private fun skip(decision: PlaybackProgressDecision): PlaybackProgressSkipReason {
        assertTrue("expected Skip but was $decision", decision is PlaybackProgressDecision.Skip)
        return (decision as PlaybackProgressDecision.Skip).reason
    }

    @Test
    fun `periodic saves are throttled by minimum position delta`() {
        val policy = PlaybackProgressPolicy()
        val first = save(policy.decide(positionSeconds = 10.0, durationSeconds = 100.0))
        assertEquals(10.0, first.positionSeconds, 0.0)
        policy.onSaveSucceeded(first)

        assertEquals(
            PlaybackProgressSkipReason.BelowMinimumInterval,
            skip(policy.decide(positionSeconds = 12.0, durationSeconds = 100.0))
        )
        assertEquals(
            PlaybackProgressSkipReason.BelowMinimumInterval,
            skip(policy.decide(positionSeconds = 14.9, durationSeconds = 100.0))
        )

        val next = save(policy.decide(positionSeconds = 15.0, durationSeconds = 100.0))
        assertEquals(15.0, next.positionSeconds, 0.0)
        policy.onSaveSucceeded(next)
        assertEquals(15.0, policy.lastSavedPositionSeconds ?: 0.0, 0.0)
    }

    @Test
    fun `seek updates use absolute delta and explicit seek saves immediately`() {
        val policy = PlaybackProgressPolicy()
        val first = save(policy.decide(40.0, 100.0))
        policy.onSaveSucceeded(first)

        val backward = save(policy.decide(33.0, 100.0))
        assertEquals(33.0, backward.positionSeconds, 0.0)
        policy.onSaveSucceeded(backward)

        val seek = save(policy.decide(34.0, 100.0, PlaybackProgressTrigger.Seek))
        assertEquals(PlaybackProgressTrigger.Seek, seek.trigger)
        assertEquals(34.0, seek.positionSeconds, 0.0)
    }

    @Test
    fun `final update always saves and duplicate final is skipped after success`() {
        val policy = PlaybackProgressPolicy()
        val periodic = save(policy.decide(10.0, 100.0))
        policy.onSaveSucceeded(periodic)

        val finalDecision = save(policy.decide(11.0, 100.0, PlaybackProgressTrigger.Final))
        assertEquals(11.0, finalDecision.positionSeconds, 0.0)
        assertEquals(PlaybackProgressTrigger.Final, finalDecision.trigger)
        policy.onSaveSucceeded(finalDecision)
        assertTrue(policy.lastSaveWasFinal)

        assertEquals(
            PlaybackProgressSkipReason.DuplicateFinal,
            skip(policy.decide(11.0, 100.0, PlaybackProgressTrigger.Final))
        )

        val moved = save(policy.decide(15.0, 100.0, PlaybackProgressTrigger.Final))
        assertEquals(15.0, moved.positionSeconds, 0.0)
    }

    @Test
    fun `failed final does not suppress retry`() {
        val policy = PlaybackProgressPolicy()
        val finalDecision = save(policy.decide(50.0, 100.0, PlaybackProgressTrigger.Final))
        policy.onSaveFailed()

        val retry = save(policy.decide(50.0, 100.0, PlaybackProgressTrigger.Final))
        assertEquals(50.0, retry.positionSeconds, 0.0)
    }

    @Test
    fun `failed periodic save does not advance throttle`() {
        val policy = PlaybackProgressPolicy()
        val first = save(policy.decide(10.0, 100.0))
        policy.onSaveFailed()

        val retry = save(policy.decide(10.0, 100.0))
        assertEquals(10.0, retry.positionSeconds, 0.0)
    }

    @Test
    fun `server ignore floor skips below five percent and accepts at floor`() {
        val policy = PlaybackProgressPolicy()
        assertEquals(
            PlaybackProgressSkipReason.BelowIgnoreFloor,
            skip(policy.decide(4.99, 100.0))
        )
        assertEquals(
            PlaybackProgressSkipReason.BelowIgnoreFloor,
            skip(policy.decide(4.99, 100.0, PlaybackProgressTrigger.Final))
        )

        val atFloor = save(policy.decide(5.0, 100.0))
        assertEquals(5.0, atFloor.positionSeconds, 0.0)
        assertFalse(atFloor.completesPlayback)
    }

    @Test
    fun `completion threshold matches server ninety five percent and bypasses throttle`() {
        val policy = PlaybackProgressPolicy()
        val before = save(policy.decide(94.0, 100.0))
        assertFalse(before.completesPlayback)
        policy.onSaveSucceeded(before)

        val completed = save(policy.decide(95.0, 100.0))
        assertTrue(completed.completesPlayback)
        assertEquals(95.0, completed.positionSeconds, 0.0)
        policy.onSaveSucceeded(completed)

        val stillCompleted = save(policy.decide(99.0, 100.0, PlaybackProgressTrigger.Final))
        assertTrue(stillCompleted.completesPlayback)
    }

    @Test
    fun `completion is reported at or above threshold even on periodic tick`() {
        val policy = PlaybackProgressPolicy()
        val completed = save(policy.decide(95.0, 100.0))
        assertTrue(completed.completesPlayback)
    }

    @Test
    fun `position is clamped to duration matching server clamp`() {
        val policy = PlaybackProgressPolicy()
        val decision = save(policy.decide(120.0, 100.0))
        assertEquals(100.0, decision.positionSeconds, 0.0)
        assertTrue(decision.completesPlayback)
    }

    @Test
    fun `invalid duration is rejected before any state change`() {
        val policy = PlaybackProgressPolicy()
        for (duration in listOf(
            0.0,
            -1.0,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY
        )) {
            assertEquals(
                PlaybackProgressSkipReason.InvalidDuration,
                skip(policy.decide(10.0, duration))
            )
        }
        assertEquals(null, policy.lastSavedPositionSeconds)
    }

    @Test
    fun `invalid position is rejected explicitly`() {
        val policy = PlaybackProgressPolicy()
        for (position in listOf(
            -0.01,
            -5.0,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY
        )) {
            assertEquals(
                PlaybackProgressSkipReason.InvalidPosition,
                skip(policy.decide(position, 100.0))
            )
        }
        assertEquals(null, policy.lastSavedPositionSeconds)
    }

    @Test
    fun `reset starts fresh throttle and final state for next item`() {
        val policy = PlaybackProgressPolicy()
        val finalDecision = save(policy.decide(50.0, 100.0, PlaybackProgressTrigger.Final))
        policy.onSaveSucceeded(finalDecision)

        policy.reset()
        assertEquals(null, policy.lastSavedPositionSeconds)
        assertFalse(policy.lastSaveWasFinal)
        val fresh = save(policy.decide(6.0, 100.0))
        assertEquals(6.0, fresh.positionSeconds, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects non-positive minimum delta`() {
        PlaybackProgressPolicy(minimumPositionDeltaSeconds = 0.0)
    }
}

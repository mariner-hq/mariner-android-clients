package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackNextUpTest {
    private val nextItem = PlaybackNextUpItem(id = "e2", title = "Next", albumId = null)

    private fun skipReason(decision: PlaybackNextUpDecision): PlaybackNextUpSkipReason {
        assertTrue("expected Skip but was $decision", decision is PlaybackNextUpDecision.Skip)
        return (decision as PlaybackNextUpDecision.Skip).reason
    }

    private fun offeredItem(decision: PlaybackNextUpDecision): PlaybackNextUpItem {
        assertTrue("expected Offer but was $decision", decision is PlaybackNextUpDecision.Offer)
        return (decision as PlaybackNextUpDecision.Offer).item
    }

    @Test
    fun `offers only when ended or near end of a known duration`() {
        val ended = PlaybackNextUpRules.decide(
            currentItemId = "e1",
            positionSeconds = 0.0,
            durationSeconds = 100.0,
            ended = true,
            nextUp = PlaybackNextUpResult.Available(nextItem)
        )
        assertEquals("e2", offeredItem(ended).id)

        val nearEnd = PlaybackNextUpRules.decide(
            currentItemId = "e1",
            positionSeconds = 96.0,
            durationSeconds = 100.0,
            ended = false,
            nextUp = PlaybackNextUpResult.Available(nextItem),
            nearEndThresholdSeconds = 5.0
        )
        assertEquals("e2", offeredItem(nearEnd).id)

        val notNear = PlaybackNextUpRules.decide(
            currentItemId = "e1",
            positionSeconds = 94.0,
            durationSeconds = 100.0,
            ended = false,
            nextUp = PlaybackNextUpResult.Available(nextItem),
            nearEndThresholdSeconds = 5.0
        )
        assertEquals(PlaybackNextUpSkipReason.NotNearEnd, skipReason(notNear))

        assertEquals(
            PlaybackNextUpSkipReason.NotNearEnd,
            skipReason(
                PlaybackNextUpRules.decide(
                    "e1",
                    positionSeconds = 99.9,
                    durationSeconds = 100.0,
                    ended = false,
                    nextUp = PlaybackNextUpResult.Available(nextItem)
                )
            )
        )
        assertTrue(PlaybackNextUpRules.isNearEnd(100.0, 100.0, ended = false))
        assertTrue(PlaybackNextUpRules.isNearEnd(0.0, null, ended = true))
        assertFalse(PlaybackNextUpRules.isNearEnd(100.0, null, ended = false))
        assertFalse(PlaybackNextUpRules.isNearEnd(100.0, 0.0, ended = false))
        assertFalse(PlaybackNextUpRules.isNearEnd(-1.0, 100.0, ended = false))
        assertFalse(PlaybackNextUpRules.isNearEnd(Double.NaN, 100.0, ended = false))
        assertFalse(
            PlaybackNextUpRules.isNearEnd(
                100.0,
                100.0,
                ended = false,
                nearEndThresholdSeconds = Double.NaN
            )
        )
        assertFalse(
            PlaybackNextUpRules.isNearEnd(
                100.0,
                100.0,
                ended = false,
                nearEndThresholdSeconds = -1.0
            )
        )
    }

    @Test
    fun `guards missing timeout self duplicate and non-playable next-up results`() {
        assertEquals(
            PlaybackNextUpSkipReason.NoNextUp,
            skipReason(
                PlaybackNextUpRules.decide(
                    "e1",
                    0.0,
                    100.0,
                    ended = true,
                    nextUp = null
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.NoNextUp,
            skipReason(
                PlaybackNextUpRules.decide(
                    "e1",
                    0.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.None
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.TimedOut,
            skipReason(
                PlaybackNextUpRules.decide(
                    "e1",
                    0.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.TimedOut
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.MissingItem,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = " ",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(nextItem)
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.MissingItem,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = "e1",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(PlaybackNextUpItem(" "))
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.SelfReference,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = "e1",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(PlaybackNextUpItem("e1"))
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.NotPlayable,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = "e1",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(
                        PlaybackNextUpItem("e2", missingSince = 123L)
                    )
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.NotPlayable,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = "e1",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(
                        PlaybackNextUpItem("e2", albumId = "album-1")
                    )
                )
            )
        )
        assertEquals(
            PlaybackNextUpSkipReason.Duplicate,
            skipReason(
                PlaybackNextUpRules.decide(
                    currentItemId = "e1",
                    positionSeconds = 0.0,
                    durationSeconds = 100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(nextItem),
                    previouslyOfferedItemId = "e2"
                )
            )
        )
    }

    @Test
    fun `gate remembers one offer per current item and resets for a new item`() {
        val gate = PlaybackNextUpGate()
        assertEquals(
            PlaybackNextUpSkipReason.MissingItem,
            skipReason(
                gate.evaluate(
                    100.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(nextItem)
                )
            )
        )

        gate.reset("e1")
        assertEquals(
            "e2",
            offeredItem(
                gate.evaluate(
                    100.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(nextItem)
                )
            ).id
        )
        assertEquals("e2", gate.offeredItemId)
        assertEquals("e1", gate.currentItemId)
        assertEquals(
            PlaybackNextUpSkipReason.Duplicate,
            skipReason(
                gate.evaluate(
                    100.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(nextItem)
                )
            )
        )

        gate.reset("e2")
        assertEquals(
            "e3",
            offeredItem(
                gate.evaluate(
                    100.0,
                    100.0,
                    ended = true,
                    nextUp = PlaybackNextUpResult.Available(PlaybackNextUpItem("e3"))
                )
            ).id
        )
    }

    @Test
    fun `next-up item eligibility mirrors Apple guards`() {
        assertTrue(PlaybackNextUpItem("e2").isPlayableCandidate)
        assertFalse(PlaybackNextUpItem(" ").isPlayableCandidate)
        assertFalse(PlaybackNextUpItem("e2", missingSince = 1L).isPlayableCandidate)
        assertFalse(PlaybackNextUpItem("e2", albumId = "a1").isPlayableCandidate)
        assertFalse(PlaybackNextUpItem(" ").hasUsableId)
        assertTrue(PlaybackNextUpItem("e2").hasUsableId)
    }
}

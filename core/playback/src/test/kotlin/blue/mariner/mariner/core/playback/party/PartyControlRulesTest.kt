package blue.mariner.mariner.core.playback.party

import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyControlRulesTest {
    private fun track(
        id: String,
        itemId: String = "i1",
        format: String = "hdmv_pgs_subtitle",
        servable: Boolean = false,
        burnable: Boolean = true
    ) = PlaybackSubtitleTrack(
        id = id,
        mediaItemId = itemId,
        format = format,
        servable = servable,
        burnable = burnable
    )

    @Test
    fun `control actions expose verified wire action names and validation`() {
        assertEquals("play", PartyControlAction.Play.wireAction)
        assertEquals("pause", PartyControlAction.Pause.wireAction)
        assertEquals("seek", PartyControlAction.Seek(1.0).wireAction)
        assertEquals("set_subtitle", PartyControlAction.SetSubtitle("t1").wireAction)

        assertNull(PartyControlRules.validate(PartyControlAction.Play))
        assertNull(PartyControlRules.validate(PartyControlAction.Pause))
        assertNull(PartyControlRules.validate(PartyControlAction.Seek(10.0)))
        assertEquals(
            PartyControlValidationError.NonFiniteSeekPosition,
            PartyControlRules.validate(PartyControlAction.Seek(Double.NaN))
        )
        assertEquals(
            PartyControlValidationError.NonFiniteSeekPosition,
            PartyControlRules.validate(PartyControlAction.Seek(Double.POSITIVE_INFINITY))
        )
        assertNull(PartyControlRules.validate(PartyControlAction.SetSubtitle("t1")))
        assertNull(PartyControlRules.validate(PartyControlAction.SetSubtitle(null)))
        assertEquals(
            PartyControlValidationError.BlankSubtitleTrackId,
            PartyControlRules.validate(PartyControlAction.SetSubtitle(" "))
        )
    }

    @Test
    fun `normalization clamps seek and trims subtitle ids`() {
        assertEquals(
            PartyControlAction.Seek(99.0),
            PartyControlRules.normalized(PartyControlAction.Seek(150.0), 100.0)
        )
        assertEquals(
            PartyControlAction.Seek(0.0),
            PartyControlRules.normalized(PartyControlAction.Seek(-5.0), 100.0)
        )
        assertEquals(
            PartyControlAction.Seek(50.0),
            PartyControlRules.normalized(PartyControlAction.Seek(50.0), 0.0)
        )
        assertNull(
            PartyControlRules.normalized(PartyControlAction.Seek(Double.NaN), 100.0)
        )
        assertEquals(
            PartyControlAction.SetSubtitle("t1"),
            PartyControlRules.normalized(PartyControlAction.SetSubtitle(" t1 "), 100.0)
        )
        assertEquals(
            PartyControlAction.SetSubtitle(null),
            PartyControlRules.normalized(PartyControlAction.SetSubtitle(null), 100.0)
        )
        assertNull(
            PartyControlRules.normalized(PartyControlAction.SetSubtitle(" "), 100.0)
        )
        assertEquals(
            PartyControlAction.Play,
            PartyControlRules.normalized(PartyControlAction.Play, 100.0)
        )
        assertEquals(99.0, PartyControlRules.normalizedSeekTarget(500.0, 100.0), 0.0)
        assertEquals(0.0, PartyControlRules.normalizedSeekTarget(Double.NaN, 100.0), 0.0)
        assertEquals(120.0, PartyControlRules.normalizedSeekTarget(120.0, Double.NaN), 0.0)
    }

    @Test
    fun `seek planning mirrors server in-window and re-mint rules`() {
        val session = PartySessionInfo(sessionId = "s1", sessionStartSeconds = 100.0)
        assertEquals(
            PartySeekPlan.InWindow(100.0),
            PartyControlRules.planSeek(99.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.InWindow(155.0),
            PartyControlRules.planSeek(155.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.ReMint(90.0),
            PartyControlRules.planSeek(90.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.ReMint(156.0),
            PartyControlRules.planSeek(156.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.ReMint(0.0),
            PartyControlRules.planSeek(-20.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.ReMint(299.0),
            PartyControlRules.planSeek(500.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.ReMint(299.0),
            PartyControlRules.planSeek(299.8, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.InWindow(120.0),
            PartyControlRules.planSeek(120.0, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.InWindow(4.0),
            PartyControlRules.planSeek(
                4.0,
                PartySessionInfo("s2", 0.0),
                currentPositionSeconds = 0.0,
                durationSeconds = 0.0
            )
        )
        assertEquals(
            PartySeekPlan.ReMint(6.0),
            PartyControlRules.planSeek(
                6.0,
                PartySessionInfo("s2", 0.0),
                currentPositionSeconds = 0.0,
                durationSeconds = 0.0
            )
        )
        assertEquals(
            PartySeekPlan.ReMint(0.0),
            PartyControlRules.planSeek(-5.0, session, 150.0, 0.0)
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(100.0, null, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(Double.NaN, session, 150.0, 300.0)
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(100.0, session, Double.NaN, 300.0)
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(
                100.0,
                PartySessionInfo("s1", Double.NaN),
                150.0,
                300.0
            )
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(
                100.0,
                PartySessionInfo("s1", -1.0),
                150.0,
                300.0
            )
        )
        assertEquals(
            PartySeekPlan.Invalid,
            PartyControlRules.planSeek(100.0, session, -1.0, 300.0)
        )
    }

    @Test
    fun `shared subtitles allow only verified burnable bitmap tracks for the item`() {
        val valid = track("t-valid")
        val text = track("t-text", format = "subrip", servable = true, burnable = false)
        val notBurnable = track("t-noburn", burnable = false)
        val otherItem = track("t-other", itemId = "i2")
        val notImage = track("t-not-image", format = "ass", burnable = false)
        val tracks = listOf(valid, text, notBurnable, otherItem, notImage)

        assertEquals(
            listOf("t-valid"),
            PartySharedSubtitles.burnableTracks(tracks, "i1").map {
                it.id
            }
        )
        assertTrue(PartySharedSubtitles.contains("t-valid", tracks, "i1"))
        assertTrue(PartySharedSubtitles.contains(" t-valid ", tracks, "i1"))
        assertFalse(PartySharedSubtitles.contains(null, tracks, "i1"))
        assertFalse(PartySharedSubtitles.contains(" ", tracks, "i1"))
        assertFalse(PartySharedSubtitles.contains("t-text", tracks, "i1"))
        assertFalse(PartySharedSubtitles.contains("t-other", tracks, "i1"))
        assertFalse(PartySharedSubtitles.contains("t-valid", tracks, "i2"))
    }

    @Test
    fun `burn request tracker dedupes observes and expires pending changes`() {
        val tracker = PartyBurnRequestTracker()
        assertFalse(tracker.isPending)
        assertTrue(tracker.shouldSendSelect("t1", currentSharedTrackId = null))
        assertTrue(tracker.shouldSendSelect("t1", currentSharedTrackId = "t2"))
        assertFalse(tracker.shouldSendSelect("t1", currentSharedTrackId = "t1"))
        assertFalse(tracker.shouldSendSelect(" ", currentSharedTrackId = null))
        assertTrue(tracker.shouldSendClear(currentSharedTrackId = "t1"))
        assertFalse(tracker.shouldSendClear(currentSharedTrackId = null))

        tracker.begin(" t1 ")
        assertTrue(tracker.isPending)
        assertEquals("t1", tracker.pendingTrackId)
        assertFalse(tracker.isClearing)
        assertFalse(tracker.shouldSendSelect("t1", currentSharedTrackId = null))
        assertTrue(tracker.shouldSendSelect("t2", currentSharedTrackId = null))
        assertTrue(tracker.shouldSendClear(currentSharedTrackId = null))
        assertFalse(tracker.observe("t2"))
        assertTrue(tracker.isPending)
        assertTrue(tracker.observe("t1"))
        assertFalse(tracker.isPending)

        tracker.begin(null)
        assertTrue(tracker.isClearing)
        assertNull(tracker.pendingTrackId)
        assertTrue(tracker.shouldSendSelect("t1", currentSharedTrackId = "t1"))
        assertFalse(tracker.shouldSendClear(currentSharedTrackId = "t1"))
        assertFalse(tracker.observe("t1"))
        assertTrue(tracker.observe(null))
        assertFalse(tracker.isPending)

        tracker.begin("t9")
        tracker.expire(PartyBurnRequestTracker.Pending.Select("t8"))
        assertTrue(tracker.isPending)
        tracker.expire(PartyBurnRequestTracker.Pending.Select("t9"))
        assertFalse(tracker.isPending)

        tracker.begin("")
        assertTrue(tracker.isClearing)
        tracker.fail()
        assertFalse(tracker.isPending)
    }
}

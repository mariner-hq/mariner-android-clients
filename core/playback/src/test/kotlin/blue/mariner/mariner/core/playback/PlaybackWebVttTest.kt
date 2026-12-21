package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackWebVttTest {
    @Test
    fun `parses WebVTT cues with settings tags entities and windows line endings`() {
        val vtt = "WEBVTT\r\n\r\nNOTE comment block\r\n\r\n1\r\n" +
            "00:00:01.000 --> 00:00:04.500 align:center\r\n" +
            "<b>Hello</b> &amp; welcome\r\n\r\n" +
            "01:02.000 --> 01:05.000\r\n" +
            "Second line<br>next\r\n\r\n" +
            "malformed --> line\r\n\r\n"

        val cues = PlaybackWebVtt.parse(vtt)

        assertEquals(2, cues.size)
        assertEquals(1.0, cues[0].startSeconds, 0.0)
        assertEquals(4.5, cues[0].endSeconds, 0.0)
        assertEquals("Hello & welcome", cues[0].text)
        assertEquals(62.0, cues[1].startSeconds, 0.0)
        assertEquals(65.0, cues[1].endSeconds, 0.0)
        assertEquals("Second linenext", cues[1].text)
    }

    @Test
    fun `parses timestamp tokens and rejects malformed or non-finite timings`() {
        assertEquals(1.5, PlaybackWebVtt.parseTimestamp("00:01.500") ?: 0.0, 0.0)
        assertEquals(3723.25, PlaybackWebVtt.parseTimestamp("01:02:03,250") ?: 0.0, 0.0)
        assertEquals(1.0, PlaybackWebVtt.parseTimestamp(" 00:00:01.000 align:center ") ?: 0.0, 0.0)
        assertNull(PlaybackWebVtt.parseTimestamp(""))
        assertNull(PlaybackWebVtt.parseTimestamp("malformed"))
        assertNull(PlaybackWebVtt.parseTimestamp("00:-1.000"))
        assertNull(PlaybackWebVtt.parseTimestamp("1:2:3:4"))
        assertNull(PlaybackWebVtt.parseTimestamp("NaN"))
        assertNull(PlaybackWebVtt.parseTimestamp("00:00:Infinity"))

        val invalidCues = PlaybackWebVtt.parse(
            "WEBVTT\n\n00:00:05.000 --> 00:00:04.000\nBackwards\n\n" +
                "bad --> time\nIgnored\n\n00:00:01.000 --> 00:00:02.000\n"
        )
        assertEquals(0, invalidCues.size)
        assertEquals(0, PlaybackWebVtt.parse("").size)
        assertEquals(0, PlaybackWebVtt.parse("WEBVTT\n\nNOTE nothing\n").size)
    }

    @Test
    fun `sync offset clamps steps and ignores non-finite values`() {
        assertEquals(-30.0, PlaybackSubtitleTiming.MIN_OFFSET_SECONDS, 0.0)
        assertEquals(30.0, PlaybackSubtitleTiming.MAX_OFFSET_SECONDS, 0.0)
        assertEquals(0.5, PlaybackSubtitleTiming.STEP_SECONDS, 0.0)

        assertEquals(0.5, PlaybackSubtitleTiming.clampOffset(0.5), 0.0)
        assertEquals(30.0, PlaybackSubtitleTiming.clampOffset(99.0), 0.0)
        assertEquals(-30.0, PlaybackSubtitleTiming.clampOffset(-99.0), 0.0)
        assertEquals(0.0, PlaybackSubtitleTiming.clampOffset(Double.NaN), 0.0)
        assertEquals(0.0, PlaybackSubtitleTiming.clampOffset(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(30.0, PlaybackSubtitleTiming.adjustOffset(29.5, 0.5), 0.0)
        assertEquals(-30.0, PlaybackSubtitleTiming.adjustOffset(-29.5, -0.5), 0.0)
        assertEquals(2.0, PlaybackSubtitleTiming.adjustOffset(2.0, Double.NaN), 0.0)
        assertEquals(1.0, PlaybackSubtitleTiming.adjustOffset(Double.NaN, 1.0), 0.0)
    }

    @Test
    fun `HLS content offset maps player and overlay time to content time`() {
        val cues = listOf(
            PlaybackSubtitleCue(120.0, 123.0, "At anchor"),
            PlaybackSubtitleCue(125.0, 127.0, "Later")
        )

        assertEquals(120.0, PlaybackSubtitleTiming.contentPositionSeconds(0.0, 120.0) ?: 0.0, 0.0)
        assertEquals(121.0, PlaybackSubtitleTiming.contentPositionSeconds(1.0, 120.0) ?: 0.0, 0.0)
        assertNull(PlaybackSubtitleTiming.contentPositionSeconds(Double.NaN, 120.0))
        assertNull(PlaybackSubtitleTiming.contentPositionSeconds(1.0, Double.POSITIVE_INFINITY))

        assertEquals(
            "At anchor",
            PlaybackSubtitleTiming.activeTextAtContentTime(cues, 1.0, 120.0)
        )
        assertEquals(
            "Later",
            PlaybackSubtitleTiming.activeTextAtContentTime(cues, 6.0, 120.0)
        )
        assertNull(PlaybackSubtitleTiming.activeTextAtContentTime(cues, 3.5, 120.0))
        assertNull(
            PlaybackSubtitleTiming.activeTextAtContentTime(
                cues,
                Double.NaN,
                120.0
            )
        )
        assertEquals(
            "At anchor",
            PlaybackSubtitleTiming.activeTextAtContentTime(cues, 1.5, 120.0, -0.5)
        )
    }

    @Test
    fun `shifting cues to an HLS window drops past cues and clamps spanning cues`() {
        val cues = listOf(
            PlaybackSubtitleCue(10.0, 20.0, "Before"),
            PlaybackSubtitleCue(110.0, 130.0, "Spanning"),
            PlaybackSubtitleCue(125.0, 130.0, "During"),
            PlaybackSubtitleCue(Double.NaN, 130.0, "Invalid"),
            PlaybackSubtitleCue(140.0, 130.0, "Reversed")
        )

        val shifted = PlaybackSubtitleTiming.shiftCuesToWindow(cues, 120.0)

        assertEquals(2, shifted.size)
        assertEquals(0.0, shifted[0].startSeconds, 0.0)
        assertEquals(10.0, shifted[0].endSeconds, 0.0)
        assertEquals("Spanning", shifted[0].text)
        assertEquals(5.0, shifted[1].startSeconds, 0.0)
        assertEquals(10.0, shifted[1].endSeconds, 0.0)
        assertEquals("During", shifted[1].text)
        assertEquals(2, PlaybackSubtitleTiming.shiftCuesToWindow(cues, 110.0).size)
        assertEquals(0, PlaybackSubtitleTiming.shiftCuesToWindow(cues, -1.0).size)
        assertEquals(0, PlaybackSubtitleTiming.shiftCuesToWindow(cues, Double.NaN).size)
        assertEquals(0, PlaybackSubtitleTiming.shiftCuesToWindow(cues, 200.0).size)
    }

    @Test
    fun `positive offsets show cues earlier and active lookup joins overlapping cues`() {
        val cues = listOf(
            PlaybackSubtitleCue(10.0, 12.0, "Hello"),
            PlaybackSubtitleCue(10.5, 11.5, "Overlay"),
            PlaybackSubtitleCue(20.0, 22.0, "Second")
        )

        assertNull(PlaybackSubtitleTiming.activeText(cues, 9.6))
        assertEquals("Hello", PlaybackSubtitleTiming.activeText(cues, 9.6, 0.5))
        assertEquals("Hello", PlaybackSubtitleTiming.activeText(cues, 12.4, -0.5))
        assertEquals("Hello\nOverlay", PlaybackSubtitleTiming.activeText(cues, 11.0))
        assertNull(PlaybackSubtitleTiming.activeText(cues, 12.0))
        assertEquals("Second", PlaybackSubtitleTiming.activeText(cues, 20.0))
        assertNull(PlaybackSubtitleTiming.activeText(cues, 22.0))
        assertNull(PlaybackSubtitleTiming.activeText(cues, Double.NaN, 0.0))
        assertNull(PlaybackSubtitleTiming.activeText(cues, 10.0, Double.POSITIVE_INFINITY))
    }
}

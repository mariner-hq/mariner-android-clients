package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMarkersTest {
    private fun marker(
        id: String,
        kind: PlaybackMarkerKind,
        start: Double,
        end: Double? = null,
        source: PlaybackMarkerSource = PlaybackMarkerSource.Embedded,
        title: String? = null
    ) = PlaybackMarker(
        id = id,
        kind = kind,
        startSeconds = start,
        endSeconds = end,
        title = title,
        source = source
    )

    @Test
    fun `markers sort by server precedence and chapters sort by start`() {
        val markers = listOf(
            marker("c2", PlaybackMarkerKind.Chapter, 300.0, 400.0, title = "Two"),
            marker("i1", PlaybackMarkerKind.Intro, 10.0, 70.0),
            marker("c1", PlaybackMarkerKind.Chapter, 60.0, title = "One"),
            marker("cr1", PlaybackMarkerKind.Credits, 2900.0, 3100.0),
            marker(
                "cr-manual",
                PlaybackMarkerKind.Credits,
                2950.0,
                3050.0,
                PlaybackMarkerSource.Manual
            ),
            marker(
                "i-detection",
                PlaybackMarkerKind.Intro,
                12.0,
                65.0,
                PlaybackMarkerSource.Detection
            ),
            marker("bad", PlaybackMarkerKind.Intro, 100.0, 100.0)
        )
        val response = PlaybackMarkersResponse(markers)

        assertEquals(listOf("c1", "c2"), response.chapters.map { it.id })
        assertEquals(
            listOf("i-detection", "i1", "bad", "cr-manual", "cr1", "c1", "c2"),
            response.orderedMarkers.map { it.id }
        )
        assertEquals("i1", response.activeSkipMarker(10.0)?.id)
        assertEquals("i-detection", response.activeSkipMarker(12.0)?.id)
        assertEquals("i1", response.activeSkipMarker(69.9)?.id)
        assertNull(response.activeSkipMarker(70.0))
        assertEquals("cr1", response.activeSkipMarker(2900.0)?.id)
        assertEquals("cr-manual", response.activeSkipMarker(2950.0)?.id)
        assertEquals("cr-manual", response.activeSkipMarker(2960.0)?.id)
        assertNull(response.activeSkipMarker(5.0))
    }

    @Test
    fun `chapters keep point-like ends and highlight by start time`() {
        val response = PlaybackMarkersResponse(
            markers = listOf(
                marker("c3", PlaybackMarkerKind.Chapter, 300.0),
                marker("i1", PlaybackMarkerKind.Intro, 120.0, 150.0),
                marker("c1", PlaybackMarkerKind.Chapter, 0.0, 90.0, title = "Opening"),
                marker("c2", PlaybackMarkerKind.Chapter, 90.0, title = "Second half"),
                marker("bad", PlaybackMarkerKind.Chapter, -5.0, title = "Invalid"),
                marker("dup", PlaybackMarkerKind.Chapter, 90.0, 30.0),
                marker("nan", PlaybackMarkerKind.Chapter, Double.NaN),
                marker("overflow", PlaybackMarkerKind.Chapter, Int.MAX_VALUE + 1.0)
            ),
            analysisStatus = PlaybackMarkerAnalysisState.Completed
        )

        assertEquals(listOf("c1", "c2", "dup", "c3"), response.chapters.map { it.id })
        assertEquals(90.0, response.chapters[0].endSeconds ?: 0.0, 0.0)
        assertNull(response.chapters[1].endSeconds)
        assertEquals(30.0, response.chapters[2].endSeconds ?: 0.0, 0.0)
        assertEquals("Opening", response.chapters[0].title)
        assertEquals(-1, response.activeChapterIndex(-1.0))
        assertEquals(0, response.activeChapterIndex(0.0))
        assertEquals(0, response.activeChapterIndex(89.9))
        assertEquals(2, response.activeChapterIndex(90.0))
        assertEquals(2, response.activeChapterIndex(299.9))
        assertEquals(3, response.activeChapterIndex(300.0))
        assertEquals(3, response.activeChapterIndex(99_999.0))
        assertEquals(-1, response.activeChapterIndex(Double.NaN))
        assertEquals(-1, response.activeChapterIndex(Double.POSITIVE_INFINITY))
        assertEquals(-1, PlaybackMarkersResponse(emptyList()).activeChapterIndex(0.0))
    }

    @Test
    fun `skip window guards boundaries invalid windows and remaining threshold`() {
        val intro = marker("i1", PlaybackMarkerKind.Intro, 10.0, 70.0)
        val credits = marker("cr", PlaybackMarkerKind.Credits, 100.0, 110.0)
        val chapter = marker("c1", PlaybackMarkerKind.Chapter, 10.0, 70.0)
        val zero = marker("zero", PlaybackMarkerKind.Intro, 20.0, 20.0)
        val reversed = marker("reversed", PlaybackMarkerKind.Intro, 30.0, 25.0)
        val nanStart = marker("nan-start", PlaybackMarkerKind.Intro, Double.NaN, 40.0)
        val nanEnd = marker("nan-end", PlaybackMarkerKind.Intro, 5.0, Double.NaN)
        val negativeStart = marker("neg", PlaybackMarkerKind.Intro, -5.0, 10.0)
        val markers =
            listOf(intro, credits, chapter, zero, reversed, nanStart, nanEnd, negativeStart)

        assertEquals("i1", PlaybackMarkers.activeSkipMarker(markers, 10.0)?.id)
        assertEquals("i1", PlaybackMarkers.activeSkipMarker(markers, 69.999)?.id)
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 70.0))
        assertEquals("cr", PlaybackMarkers.activeSkipMarker(markers, 100.0)?.id)
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 110.0))
        assertNull(PlaybackMarkers.activeSkipMarker(markers, Double.NaN))
        assertNull(PlaybackMarkers.activeSkipMarker(markers, Double.POSITIVE_INFINITY))
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 80.0))
        assertEquals(
            "i1",
            PlaybackMarkers.activeSkipMarker(markers, 50.0, thresholdSeconds = 19.9)?.id
        )
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 50.0, thresholdSeconds = 20.0))
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 50.0, thresholdSeconds = -1.0))
        assertNull(PlaybackMarkers.activeSkipMarker(markers, 50.0, thresholdSeconds = Double.NaN))
        assertTrue(intro.isSkippable)
        assertTrue(credits.isSkippable)
        assertFalse(chapter.isSkippable)
        assertFalse(zero.isSkippable)
        assertFalse(reversed.isSkippable)
        assertFalse(nanStart.isSkippable)
        assertFalse(nanEnd.isSkippable)
        assertFalse(negativeStart.isSkippable)
        assertTrue(chapter.isChapter)
    }

    @Test
    fun `wire kinds sources and analysis states map additively`() {
        assertEquals(PlaybackMarkerKind.Chapter, PlaybackMarkerKind.fromWire(" Chapter "))
        assertEquals(PlaybackMarkerKind.Intro, PlaybackMarkerKind.fromWire("intro"))
        assertEquals(PlaybackMarkerKind.Credits, PlaybackMarkerKind.fromWire("credits"))
        assertNull(PlaybackMarkerKind.fromWire("trailer"))
        assertNull(PlaybackMarkerKind.fromWire(null))

        assertEquals(PlaybackMarkerSource.Manual, PlaybackMarkerSource.fromWire("manual"))
        assertEquals(PlaybackMarkerSource.Detection, PlaybackMarkerSource.fromWire("detection"))
        assertEquals(PlaybackMarkerSource.Embedded, PlaybackMarkerSource.fromWire("embedded"))
        assertNull(PlaybackMarkerSource.fromWire("unknown"))
        assertTrue(
            PlaybackMarkerSource.Manual.precedence < PlaybackMarkerSource.Detection.precedence
        )
        assertTrue(
            PlaybackMarkerSource.Detection.precedence < PlaybackMarkerSource.Embedded.precedence
        )

        assertEquals(
            PlaybackMarkerAnalysisState.Absent,
            PlaybackMarkerAnalysisState.fromWire("absent")
        )
        assertEquals(
            PlaybackMarkerAnalysisState.Pending,
            PlaybackMarkerAnalysisState.fromWire("pending")
        )
        assertEquals(
            PlaybackMarkerAnalysisState.Completed,
            PlaybackMarkerAnalysisState.fromWire("completed")
        )
        assertEquals(
            PlaybackMarkerAnalysisState.Failed,
            PlaybackMarkerAnalysisState.fromWire("failed")
        )
        assertEquals(
            PlaybackMarkerAnalysisState.Unknown,
            PlaybackMarkerAnalysisState.fromWire("new")
        )
        assertTrue(PlaybackMarkerAnalysisState.Absent.isPending)
        assertTrue(PlaybackMarkerAnalysisState.Pending.isPending)
        assertFalse(PlaybackMarkerAnalysisState.Completed.isPending)
        assertFalse(PlaybackMarkerAnalysisState.Failed.isPending)
        assertFalse(PlaybackMarkerAnalysisState.Unknown.isPending)
        assertTrue(
            PlaybackMarkersResponse(
                emptyList(),
                PlaybackMarkerAnalysisState.Pending
            ).isAnalysisPending
        )
        assertFalse(PlaybackMarkersResponse(emptyList()).isAnalysisPending)
    }

    @Test
    fun `manual marker times validate server interval and duration rules`() {
        assertNull(PlaybackMarkerTimes(0.0, 10.0).validate(knownDurationSeconds = 100.0))
        assertNull(PlaybackMarkerTimes(0.0, 100.5).validate(knownDurationSeconds = 100.0))
        assertEquals(
            PlaybackMarkerValidationError.ExceedsDuration,
            PlaybackMarkerTimes(0.0, 100.6).validate(knownDurationSeconds = 100.0)
        )
        assertEquals(
            PlaybackMarkerValidationError.NonFinite,
            PlaybackMarkerTimes(Double.NaN, 10.0).validate()
        )
        assertEquals(
            PlaybackMarkerValidationError.NonFinite,
            PlaybackMarkerTimes(0.0, Double.POSITIVE_INFINITY).validate()
        )
        assertEquals(
            PlaybackMarkerValidationError.NegativeStart,
            PlaybackMarkerTimes(-0.1, 10.0).validate()
        )
        assertEquals(
            PlaybackMarkerValidationError.EndNotAfterStart,
            PlaybackMarkerTimes(10.0, 10.0).validate()
        )
        assertEquals(
            PlaybackMarkerValidationError.EndNotAfterStart,
            PlaybackMarkerTimes(10.0, 9.0).validate()
        )
        assertNull(PlaybackMarkerTimes(0.0, 500.0).validate(knownDurationSeconds = Double.NaN))
        assertTrue(PlaybackMarkerTimes(5.0, 95.0).isValid(knownDurationSeconds = 100.0))

        val update = PlaybackManualMarkersUpdate(
            intro = PlaybackMarkerUpdate.SetTimes(PlaybackMarkerTimes(5.0, 95.0)),
            credits = PlaybackMarkerUpdate.SetTimes(PlaybackMarkerTimes(90.0, 80.0))
        )
        assertEquals(PlaybackMarkerValidationError.EndNotAfterStart, update.validate(100.0))
        assertFalse(update.isValid(100.0))
        val clearing = PlaybackManualMarkersUpdate(
            intro = PlaybackMarkerUpdate.Clear,
            credits = PlaybackMarkerUpdate.Leave
        )
        assertTrue(clearing.isValid(100.0))
        assertEquals(PlaybackMarkerUpdate.Leave, PlaybackManualMarkersUpdate().intro)
        assertEquals(PlaybackMarkerUpdate.Leave, PlaybackManualMarkersUpdate().credits)
    }
}

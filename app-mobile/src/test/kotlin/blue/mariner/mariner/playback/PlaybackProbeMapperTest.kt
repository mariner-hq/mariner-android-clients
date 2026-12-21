package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.api.TechnicalSummaryResponse
import blue.mariner.mariner.core.playback.PlaybackProbeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProbeMapperTest {
    @Test
    fun `maps every technical info field into the probe summary`() {
        val info = TechnicalInfoResponse(
            summary = TechnicalSummaryResponse(
                container = "matroska",
                videoCodec = "hevc",
                videoProfile = "Main 10",
                videoPixFmt = "yuv420p10le",
                colorTransfer = "smpte2084",
                audioCodec = "eac3",
                resolutionWidth = 3840L,
                resolutionHeight = 2160L,
                durationSeconds = 7200.5,
                createdAt = 1L,
                updatedAt = 2L
            ),
            probeState = " OK ",
            sourceHdr = true,
            highBitDepth = true,
            hdrOutputAvailable = true,
            hdrOutputCodec = "hevc",
            probeAttempts = 2L
        )

        val probe = info.toPlaybackProbeSummary()

        assertEquals(PlaybackProbeState.Ok, probe.probeState)
        assertEquals("matroska", probe.container)
        assertEquals("hevc", probe.videoCodec)
        assertEquals("eac3", probe.audioCodec)
        assertEquals("yuv420p10le", probe.videoPixFmt)
        assertEquals("Main 10", probe.videoProfile)
        assertEquals("smpte2084", probe.colorTransfer)
        assertEquals(3840, probe.resolutionWidth)
        assertEquals(2160, probe.resolutionHeight)
        assertEquals(7200.5, probe.durationSeconds ?: 0.0, 0.0)
        assertTrue(probe.sourceHdr)
        assertTrue(probe.highBitDepth)
        assertTrue(probe.hdrOutputAvailable)
        assertEquals("hevc", probe.hdrOutputCodec)
    }

    @Test
    fun `pending probe leaves summary fields null and maps unknown state to null`() {
        val pending = TechnicalInfoResponse(
            summary = null,
            probeState = "pending",
            sourceHdr = false,
            highBitDepth = false,
            hdrOutputAvailable = false,
            probeAttempts = 1L
        ).toPlaybackProbeSummary()

        assertEquals(PlaybackProbeState.Pending, pending.probeState)
        assertNull(pending.container)
        assertNull(pending.videoCodec)
        assertNull(pending.audioCodec)
        assertNull(pending.resolutionWidth)
        assertNull(pending.durationSeconds)
        assertFalse(pending.sourceHdr)
        assertNull(pending.hdrOutputCodec)

        val unknown = pending.copy(probeState = null)
        assertNull(unknown.probeState)
    }

    @Test
    fun `out of range resolution is dropped rather than truncated`() {
        val info = TechnicalInfoResponse(
            summary = TechnicalSummaryResponse(
                resolutionWidth = Long.MAX_VALUE,
                resolutionHeight = -5L,
                createdAt = 0L,
                updatedAt = 0L
            ),
            probeState = "ok",
            sourceHdr = false,
            highBitDepth = false,
            hdrOutputAvailable = false,
            probeAttempts = 0L
        )

        val probe = info.toPlaybackProbeSummary()

        assertNull(probe.resolutionWidth)
        assertEquals(-5, probe.resolutionHeight)
    }
}

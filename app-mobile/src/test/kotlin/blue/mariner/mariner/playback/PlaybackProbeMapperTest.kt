package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.api.TechnicalSummaryResponse
import blue.mariner.mariner.core.playback.PlaybackAudioSelection
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPlan
import blue.mariner.mariner.core.playback.PlaybackProbeState
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.core.playback.toPlaybackProbeSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProbeMapperTest {
    @Test
    fun `only explicit choices can map descriptive audio and stale choices expire`() {
        val main = AudioTrackResponse(2, "aac", "en")
        val described = AudioTrackResponse(12, "opus", " FRA ", visualImpaired = true)
        val info = sampleTechnicalInfo(audioTracks = listOf(main, described)).copy(
            hlsAudioSelection = true,
            preferredAudioIndex = 2
        )
        val audio = PlaybackAudioSelection()
        val probe = audio.probe(info)
        val choice = audio.choices().single { it.audioDescription }
        val direct = PlaybackPlan(PlaybackMode.Direct, PlaybackReason.DirectSupported)
        val hls = PlaybackPlan(PlaybackMode.Hls, PlaybackReason.PlaybackError, requestHdr = true)
        assertNull(audio.switch(choice, direct, probe))
        assertEquals("fra", audio.switch(choice, hls, probe)?.audioLanguage)
        assertEquals(hls.copy(audioIndex = 12), audio.manualPlan)
        assertEquals(12L, audio.probe(info).hlsAudioIndex)
        assertTrue(audio.choices().single { it.selected }.audioDescription)
        audio.reset()
        audio.probe(info)
        audio.choices()
        assertNull(audio.switch(choice, hls, probe))
        for (invalid in listOf(
            info.copy(hlsAudioSelection = false),
            info.copy(summary = null),
            info.copy(audioTracks = listOf(main)),
            info.copy(audioTracks = listOf(main, main)),
            info.copy(audioTracks = listOf(main, described.copy(trackIndex = -1)))
        )) {
            assertNull(audio.probe(invalid).hlsAudioIndex)
            assertTrue(audio.choices().isEmpty())
        }
    }

    @Test
    fun `only advertised main audio mappings survive and a launch stays on one index`() {
        val info = sampleTechnicalInfo(
            audioTracks = listOf(
                AudioTrackResponse(2, "aac", "en"),
                AudioTrackResponse(7, "opus", "fr"),
                AudioTrackResponse(9, commentary = true),
                AudioTrackResponse(12, visualImpaired = true)
            )
        ).copy(preferredAudioIndex = 7L, hlsAudioSelection = true)
        val selection = PlaybackAudioSelection()
        val probe = selection.probe(info)
        assertEquals(7L, probe.hlsAudioIndex)
        assertEquals("fr", probe.audioLanguage)
        assertEquals("opus", probe.audioCodec)
        assertEquals(7L, selection.probe(info.copy(preferredAudioIndex = 2L)).hlsAudioIndex)
        selection.reset()
        assertNull(selection.probe(info.copy(hlsAudioSelection = false)).hlsAudioIndex)
        assertNull(selection.probe(info).hlsAudioIndex)
        for (index in listOf(9L, 12L, 3L, -1L)) {
            val invalid = info.copy(preferredAudioIndex = index)
            assertNull(invalid.toPlaybackProbeSummary().hlsAudioIndex)
        }
    }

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

package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlannerTest {
    private fun probe(
        container: String? = "mp4",
        video: String? = "h264",
        audio: String? = "aac",
        pixFmt: String? = "yuv420p",
        profile: String? = null,
        colorTransfer: String? = null,
        sourceHdr: Boolean = false,
        highBitDepth: Boolean = false,
        hdrOutputAvailable: Boolean = false,
        hdrOutputCodec: String? = null,
        state: PlaybackProbeState? = PlaybackProbeState.Ok
    ) = PlaybackProbeSummary(
        probeState = state,
        container = container,
        videoCodec = video,
        audioCodec = audio,
        videoPixFmt = pixFmt,
        videoProfile = profile,
        colorTransfer = colorTransfer,
        durationSeconds = 3600.0,
        sourceHdr = sourceHdr,
        highBitDepth = highBitDepth,
        hdrOutputAvailable = hdrOutputAvailable,
        hdrOutputCodec = hdrOutputCodec
    )

    private val hdrCapabilities = PlaybackCapabilities(
        highBitDepthVideoCodecs = setOf("hevc", "vp9", "av1"),
        hdrVideoCodecs = setOf("hevc", "av1")
    )

    @Test
    fun `probe state maps wire values additively`() {
        assertEquals(PlaybackProbeState.Pending, PlaybackProbeState.fromWire("pending"))
        assertEquals(PlaybackProbeState.Ok, PlaybackProbeState.fromWire(" OK "))
        assertEquals(PlaybackProbeState.Failed, PlaybackProbeState.fromWire("failed"))
        assertNull(PlaybackProbeState.fromWire("unknown"))
        assertNull(PlaybackProbeState.fromWire(null))
    }

    @Test
    fun `mp4 h264 aac plays directly`() {
        val plan = PlaybackPlanner.plan(probe())

        assertEquals(PlaybackMode.Direct, plan.mode)
        assertEquals(PlaybackReason.DirectSupported, plan.reason)
        assertFalse(plan.requestHdr)
    }

    @Test
    fun `mp4 hevc ac3 plays directly and Media3 containers include mkv webm and ts`() {
        val hevc = PlaybackPlanner.plan(probe(video = "hevc", audio = "ac3"))
        assertEquals(PlaybackMode.Direct, hevc.mode)

        for (container in listOf("matroska", "webm", "mpegts", "ts", "avi", "flv")) {
            val plan = PlaybackPlanner.plan(probe(container = container))
            assertEquals(container, PlaybackMode.Direct, plan.mode)
            assertEquals(PlaybackReason.DirectSupported, plan.reason)
        }
    }

    @Test
    fun `comma joined and mixed case container tokens are supported`() {
        val plan = PlaybackPlanner.plan(probe(container = "mov,MP4,m4a,3gp,3g2,mj2"))

        assertEquals(PlaybackMode.Direct, plan.mode)
        assertEquals(PlaybackReason.DirectSupported, plan.reason)
    }

    @Test
    fun `unsupported container falls back to HLS`() {
        val plan = PlaybackPlanner.plan(probe(container = "asf"))

        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.ContainerUnsupported, plan.reason)
    }

    @Test
    fun `unsupported video codec falls back to HLS`() {
        val plan = PlaybackPlanner.plan(probe(video = "theora"))

        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.VideoCodecUnsupported, plan.reason)
    }

    @Test
    fun `unsupported audio codec falls back to HLS`() {
        val plan = PlaybackPlanner.plan(probe(audio = "dts"))

        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.AudioCodecUnsupported, plan.reason)
    }

    @Test
    fun `audio only native formats direct play and unsupported audio falls back`() {
        val mp3 = PlaybackPlanner.plan(probe(container = "mp3", video = null, audio = "mp3"))
        assertEquals(PlaybackMode.Direct, mp3.mode)
        assertEquals(PlaybackReason.DirectSupported, mp3.reason)

        val flac = PlaybackPlanner.plan(probe(container = "flac", video = null, audio = "flac"))
        assertEquals(PlaybackMode.Direct, flac.mode)

        val wav = PlaybackPlanner.plan(probe(container = "wav", video = null, audio = "pcm_s16le"))
        assertEquals(PlaybackMode.Direct, wav.mode)

        val unknownContainer = PlaybackPlanner.plan(
            probe(container = "aiff", video = null, audio = "pcm_s16le")
        )
        assertEquals(PlaybackMode.Hls, unknownContainer.mode)
        assertEquals(PlaybackReason.ContainerUnsupported, unknownContainer.reason)

        val ogg = PlaybackPlanner.plan(probe(container = "ogg", video = null, audio = "vorbis"))
        assertEquals(PlaybackMode.Direct, ogg.mode)

        val unknownCodec = PlaybackPlanner.plan(
            probe(container = "mp3", video = null, audio = "dts")
        )
        assertEquals(PlaybackMode.Hls, unknownCodec.mode)
        assertEquals(PlaybackReason.AudioCodecUnsupported, unknownCodec.reason)
    }

    @Test
    fun `missing pending failed and incomplete probes fall back to HLS`() {
        val unavailable = PlaybackPlanner.plan(null)
        assertEquals(PlaybackMode.Hls, unavailable.mode)
        assertEquals(PlaybackReason.ProbeUnavailable, unavailable.reason)

        val pending = PlaybackPlanner.plan(probe(state = PlaybackProbeState.Pending))
        assertEquals(PlaybackMode.Hls, pending.mode)
        assertEquals(PlaybackReason.ProbePending, pending.reason)

        val failed = PlaybackPlanner.plan(probe(state = PlaybackProbeState.Failed))
        assertEquals(PlaybackMode.Hls, failed.mode)
        assertEquals(PlaybackReason.ProbeFailed, failed.reason)

        val unknownState = PlaybackPlanner.plan(probe(state = null))
        assertEquals(PlaybackMode.Hls, unknownState.mode)
        assertEquals(PlaybackReason.ProbeIncomplete, unknownState.reason)

        val missingSummary = PlaybackPlanner.plan(
            probe(container = null, video = null, audio = null)
        )
        assertEquals(PlaybackMode.Hls, missingSummary.mode)
        assertEquals(PlaybackReason.ProbeIncomplete, missingSummary.reason)

        val noCodecs = PlaybackPlanner.plan(probe(video = null, audio = null))
        assertEquals(PlaybackMode.Hls, noCodecs.mode)
        assertEquals(PlaybackReason.ProbeIncomplete, noCodecs.reason)
    }

    @Test
    fun `high bit depth defaults to HLS and can direct play with device capability`() {
        val pixFmt = probe(video = "h264", pixFmt = "yuv420p10le")
        val fallback = PlaybackPlanner.plan(pixFmt)
        assertEquals(PlaybackMode.Hls, fallback.mode)
        assertEquals(PlaybackReason.HighBitDepth, fallback.reason)

        val profile = probe(video = "hevc", profile = "Main 10")
        assertEquals(PlaybackReason.HighBitDepth, PlaybackPlanner.plan(profile).reason)

        val capable = PlaybackCapabilities(
            highBitDepthVideoCodecs = setOf("hevc")
        )
        val direct = PlaybackPlanner.plan(probe(video = "hevc", pixFmt = "yuv420p10le"), capable)
        assertEquals(PlaybackMode.Direct, direct.mode)
        assertEquals(PlaybackReason.DirectSupported, direct.reason)

        val wrongCodec = PlaybackPlanner.plan(
            probe(video = "hevc", pixFmt = "yuv420p10le"),
            PlaybackCapabilities(highBitDepthVideoCodecs = setOf("vp9"))
        )
        assertEquals(PlaybackReason.HighBitDepth, wrongCodec.reason)
    }

    @Test
    fun `HDR falls back to HLS unless device can decode and present source HDR`() {
        val hdrProbe = probe(
            video = "hevc",
            pixFmt = "yuv420p10le",
            sourceHdr = true,
            highBitDepth = true
        )
        val fallback = PlaybackPlanner.plan(hdrProbe)
        assertEquals(PlaybackMode.Hls, fallback.mode)
        assertEquals(PlaybackReason.HdrUnsupported, fallback.reason)
        assertFalse(fallback.requestHdr)

        val highBitOnly = PlaybackCapabilities(highBitDepthVideoCodecs = setOf("hevc"))
        assertEquals(
            PlaybackReason.HdrUnsupported,
            PlaybackPlanner.plan(hdrProbe, highBitOnly).reason
        )

        val direct = PlaybackPlanner.plan(hdrProbe, hdrCapabilities)
        assertEquals(PlaybackMode.Direct, direct.mode)
        assertEquals(PlaybackReason.DirectSupported, direct.reason)
        assertFalse(direct.requestHdr)
    }

    @Test
    fun `derives HDR and high bit depth from transfer and pix fmt when flags are absent`() {
        val hdr = probe(video = "hevc", colorTransfer = "smpte2084", pixFmt = "yuv420p10le")
        assertEquals(PlaybackReason.HdrUnsupported, PlaybackPlanner.plan(hdr).reason)

        val hlg = probe(video = "hevc", colorTransfer = "arib-std-b67", pixFmt = "yuv420p10le")
        assertEquals(PlaybackReason.HdrUnsupported, PlaybackPlanner.plan(hlg).reason)

        val tenBit = probe(video = "hevc", pixFmt = "yuv420p10le")
        assertEquals(PlaybackReason.HighBitDepth, PlaybackPlanner.plan(tenBit).reason)
    }

    @Test
    fun `HDR opt in requires server output and device HDR codec support`() {
        val hdrProbe = probe(
            video = "h264",
            pixFmt = "yuv420p10le",
            sourceHdr = true,
            highBitDepth = true,
            hdrOutputAvailable = true,
            hdrOutputCodec = "hevc"
        )
        val plan = PlaybackPlanner.plan(hdrProbe, hdrCapabilities)
        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.HdrUnsupported, plan.reason)
        assertTrue(plan.requestHdr)

        val serverUnavailable = hdrProbe.copy(hdrOutputAvailable = false)
        assertFalse(PlaybackPlanner.plan(serverUnavailable, hdrCapabilities).requestHdr)

        val missingCodec = hdrProbe.copy(hdrOutputCodec = null)
        assertFalse(PlaybackPlanner.plan(missingCodec, hdrCapabilities).requestHdr)

        val unsupportedCodec = probe(
            video = "h264",
            sourceHdr = true,
            highBitDepth = true,
            hdrOutputAvailable = true,
            hdrOutputCodec = "av1"
        )
        val onlyHevc = PlaybackCapabilities(hdrVideoCodecs = setOf("hevc"))
        assertFalse(PlaybackPlanner.plan(unsupportedCodec, onlyHevc).requestHdr)

        val sdrProbe =
            probe(video = "h264", audio = "dts", hdrOutputAvailable = true, hdrOutputCodec = "hevc")
        assertFalse(PlaybackPlanner.plan(sdrProbe, hdrCapabilities).requestHdr)
    }

    @Test
    fun `expected mode hides probe fallbacks and incomplete predictions`() {
        assertEquals(PlaybackMode.Direct, PlaybackPlanner.expectedMode(probe()))
        assertEquals(
            PlaybackMode.Hls,
            PlaybackPlanner.expectedMode(probe(container = "matroska", video = "theora"))
        )
        assertNull(PlaybackPlanner.expectedMode(null))
        assertNull(PlaybackPlanner.expectedMode(probe(state = PlaybackProbeState.Pending)))
        assertNull(PlaybackPlanner.expectedMode(probe(state = PlaybackProbeState.Failed)))
        assertNull(PlaybackPlanner.expectedMode(probe(container = null)))
        assertNull(PlaybackPlanner.expectedMode(probe(video = null, audio = null)))
    }

    @Test
    fun `fallback after playback error reports HLS and preserves HDR opt in`() {
        val hdrProbe = probe(
            video = "h264",
            sourceHdr = true,
            highBitDepth = true,
            hdrOutputAvailable = true,
            hdrOutputCodec = "hevc"
        )
        val plan = PlaybackPlanner.fallbackAfterPlaybackError(hdrProbe, hdrCapabilities)
        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.PlaybackError, plan.reason)
        assertTrue(plan.requestHdr)

        val noProbe = PlaybackPlanner.fallbackAfterPlaybackError(null)
        assertEquals(PlaybackMode.Hls, noProbe.mode)
        assertEquals(PlaybackReason.PlaybackError, noProbe.reason)
        assertFalse(noProbe.requestHdr)
    }

    @Test
    fun `codec aliases normalize for planning`() {
        assertEquals(
            PlaybackMode.Direct,
            PlaybackPlanner.plan(probe(video = "avc1", audio = "aac_latm")).mode
        )
        assertEquals(
            PlaybackMode.Direct,
            PlaybackPlanner.plan(probe(video = "hvc1", audio = "ac3")).mode
        )
        assertEquals(
            PlaybackMode.Direct,
            PlaybackPlanner.plan(probe(video = "av01", audio = "opus")).mode
        )
    }

    @Test
    fun `resume position ignores completed and invalid states and clamps to duration`() {
        assertEquals(120.0, PlaybackPlanner.resumePosition(120.0, completed = false), 0.0)
        assertEquals(
            100.0,
            PlaybackPlanner.resumePosition(120.0, completed = false, knownDurationSeconds = 100.0),
            0.0
        )
        assertEquals(0.0, PlaybackPlanner.resumePosition(120.0, completed = true), 0.0)
        assertEquals(0.0, PlaybackPlanner.resumePosition(0.0, completed = false), 0.0)
        assertEquals(0.0, PlaybackPlanner.resumePosition(-5.0, completed = false), 0.0)
        assertEquals(0.0, PlaybackPlanner.resumePosition(Double.NaN, completed = false), 0.0)
        assertEquals(
            120.0,
            PlaybackPlanner.resumePosition(120.0, completed = false, knownDurationSeconds = 0.0),
            0.0
        )
        assertEquals(0.0, PlaybackPlanner.resumePosition(Double.POSITIVE_INFINITY, false), 0.0)
    }
}

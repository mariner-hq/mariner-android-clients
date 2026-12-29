package blue.mariner.mariner.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlannerTest {
    private val probe = PlaybackProbeSummary(
        probeState = PlaybackProbeState.Ok,
        container = "mp4",
        videoCodec = "h264",
        audioCodec = "aac",
        videoPixFmt = "yuv420p",
        durationSeconds = 3600.0
    )
    private val tenBitHevc = probe.copy(videoCodec = "hevc", videoPixFmt = "yuv420p10le")
    private val hdrProbe = probe.copy(
        sourceHdr = true,
        highBitDepth = true,
        hdrOutputAvailable = true,
        hdrOutputCodec = "hevc"
    )

    private fun assertHls(input: PlaybackProbeSummary?, reason: PlaybackReason) {
        val plan = PlaybackPlanner.plan(input)
        assertEquals(input.toString(), PlaybackMode.Hls, plan.mode)
        assertEquals(input.toString(), reason, plan.reason)
    }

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
        val plan = PlaybackPlanner.plan(probe)

        assertEquals(PlaybackMode.Direct, plan.mode)
        assertEquals(PlaybackReason.DirectSupported, plan.reason)
        assertFalse(plan.requestHdr)
    }

    @Test
    fun `mp4 hevc ac3 plays directly and Media3 containers include mkv webm and ts`() {
        val hevc = PlaybackPlanner.plan(probe.copy(videoCodec = "hevc", audioCodec = "ac3"))
        assertEquals(PlaybackMode.Direct, hevc.mode)

        for (container in listOf("matroska", "webm", "mpegts", "ts", "avi", "flv")) {
            val plan = PlaybackPlanner.plan(probe.copy(container = container))
            assertEquals(container, PlaybackMode.Direct, plan.mode)
            assertEquals(PlaybackReason.DirectSupported, plan.reason)
        }
    }

    @Test
    fun `comma joined and mixed case container tokens are supported`() {
        val plan = PlaybackPlanner.plan(probe.copy(container = "mov,MP4,m4a,3gp,3g2,mj2"))

        assertEquals(PlaybackMode.Direct, plan.mode)
        assertEquals(PlaybackReason.DirectSupported, plan.reason)
    }

    @Test
    fun `unsupported container falls back to HLS`() {
        assertHls(probe.copy(container = "asf"), PlaybackReason.ContainerUnsupported)
    }

    @Test
    fun `unsupported video codec falls back to HLS`() {
        assertHls(probe.copy(videoCodec = "theora"), PlaybackReason.VideoCodecUnsupported)
    }

    @Test
    fun `unsupported audio codec falls back to HLS`() {
        assertHls(probe.copy(audioCodec = "dts"), PlaybackReason.AudioCodecUnsupported)
    }

    @Test
    fun `audio only native formats direct play and unsupported audio falls back`() {
        val audioOnly = probe.copy(videoCodec = null)
        for ((container, codec) in listOf(
            "mp3" to "mp3",
            "flac" to "flac",
            "wav" to "pcm_s16le",
            "ogg" to "vorbis"
        )) {
            val plan = PlaybackPlanner.plan(
                audioOnly.copy(container = container, audioCodec = codec)
            )
            assertEquals(container, PlaybackMode.Direct, plan.mode)
            assertEquals(container, PlaybackReason.DirectSupported, plan.reason)
        }
        assertHls(
            audioOnly.copy(container = "aiff", audioCodec = "pcm_s16le"),
            PlaybackReason.ContainerUnsupported
        )
        assertHls(
            audioOnly.copy(container = "mp3", audioCodec = "dts"),
            PlaybackReason.AudioCodecUnsupported
        )
    }

    @Test
    fun `missing pending failed and incomplete probes fall back to HLS`() {
        assertHls(null, PlaybackReason.ProbeUnavailable)
        assertHls(probe.copy(probeState = PlaybackProbeState.Pending), PlaybackReason.ProbePending)
        assertHls(probe.copy(probeState = PlaybackProbeState.Failed), PlaybackReason.ProbeFailed)
        assertHls(probe.copy(probeState = null), PlaybackReason.ProbeIncomplete)
        assertHls(
            probe.copy(container = null, videoCodec = null, audioCodec = null),
            PlaybackReason.ProbeIncomplete
        )

        assertHls(probe.copy(videoCodec = null, audioCodec = null), PlaybackReason.ProbeIncomplete)
    }

    @Test
    fun `high bit depth defaults to HLS and can direct play with device capability`() {
        val pixFmt = probe.copy(videoCodec = "h264", videoPixFmt = "yuv420p10le")
        val fallback = PlaybackPlanner.plan(pixFmt)
        assertEquals(PlaybackMode.Hls, fallback.mode)
        assertEquals(PlaybackReason.HighBitDepth, fallback.reason)

        val profile = probe.copy(videoCodec = "hevc", videoProfile = "Main 10")
        assertEquals(PlaybackReason.HighBitDepth, PlaybackPlanner.plan(profile).reason)

        val capable = PlaybackCapabilities(
            highBitDepthVideoCodecs = setOf("hevc")
        )
        val direct = PlaybackPlanner.plan(tenBitHevc, capable)
        assertEquals(PlaybackMode.Direct, direct.mode)
        assertEquals(PlaybackReason.DirectSupported, direct.reason)

        val wrongCodec = PlaybackPlanner.plan(
            tenBitHevc,
            PlaybackCapabilities(highBitDepthVideoCodecs = setOf("vp9"))
        )
        assertEquals(PlaybackReason.HighBitDepth, wrongCodec.reason)
    }

    @Test
    fun `HDR falls back to HLS unless device can decode and present source HDR`() {
        val source = tenBitHevc.copy(sourceHdr = true, highBitDepth = true)
        val fallback = PlaybackPlanner.plan(source)
        assertEquals(PlaybackMode.Hls, fallback.mode)
        assertEquals(PlaybackReason.HdrUnsupported, fallback.reason)
        assertFalse(fallback.requestHdr)

        val highBitOnly = PlaybackCapabilities(highBitDepthVideoCodecs = setOf("hevc"))
        assertEquals(
            PlaybackReason.HdrUnsupported,
            PlaybackPlanner.plan(source, highBitOnly).reason
        )

        val direct = PlaybackPlanner.plan(source, hdrCapabilities)
        assertEquals(PlaybackMode.Direct, direct.mode)
        assertEquals(PlaybackReason.DirectSupported, direct.reason)
        assertFalse(direct.requestHdr)
    }

    @Test
    fun `derives HDR and high bit depth from transfer and pix fmt when flags are absent`() {
        val hdr = tenBitHevc.copy(colorTransfer = "smpte2084")
        assertEquals(PlaybackReason.HdrUnsupported, PlaybackPlanner.plan(hdr).reason)

        val hlg = tenBitHevc.copy(colorTransfer = "arib-std-b67")
        assertEquals(PlaybackReason.HdrUnsupported, PlaybackPlanner.plan(hlg).reason)

        assertEquals(PlaybackReason.HighBitDepth, PlaybackPlanner.plan(tenBitHevc).reason)
    }

    @Test
    fun `HDR opt in requires server output and device HDR codec support`() {
        val tenBit = hdrProbe.copy(videoPixFmt = "yuv420p10le")
        val plan = PlaybackPlanner.plan(tenBit, hdrCapabilities)
        assertEquals(PlaybackMode.Hls, plan.mode)
        assertEquals(PlaybackReason.HdrUnsupported, plan.reason)
        assertTrue(plan.requestHdr)

        val serverUnavailable = tenBit.copy(hdrOutputAvailable = false)
        assertFalse(PlaybackPlanner.plan(serverUnavailable, hdrCapabilities).requestHdr)

        val missingCodec = tenBit.copy(hdrOutputCodec = null)
        assertFalse(PlaybackPlanner.plan(missingCodec, hdrCapabilities).requestHdr)

        val unsupportedCodec = hdrProbe.copy(hdrOutputCodec = "av1")
        val onlyHevc = PlaybackCapabilities(hdrVideoCodecs = setOf("hevc"))
        assertFalse(PlaybackPlanner.plan(unsupportedCodec, onlyHevc).requestHdr)

        val sdrProbe =
            probe.copy(
                videoCodec = "h264",
                audioCodec = "dts",
                hdrOutputAvailable = true,
                hdrOutputCodec = "hevc"
            )
        assertFalse(PlaybackPlanner.plan(sdrProbe, hdrCapabilities).requestHdr)
    }

    @Test
    fun `expected mode hides probe fallbacks and incomplete predictions`() {
        assertEquals(PlaybackMode.Direct, PlaybackPlanner.expectedMode(probe))
        assertEquals(
            PlaybackMode.Hls,
            PlaybackPlanner.expectedMode(probe.copy(container = "matroska", videoCodec = "theora"))
        )
        assertNull(PlaybackPlanner.expectedMode(null))
        assertNull(
            PlaybackPlanner.expectedMode(probe.copy(probeState = PlaybackProbeState.Pending))
        )
        assertNull(PlaybackPlanner.expectedMode(probe.copy(probeState = PlaybackProbeState.Failed)))
        assertNull(PlaybackPlanner.expectedMode(probe.copy(container = null)))
        assertNull(PlaybackPlanner.expectedMode(probe.copy(videoCodec = null, audioCodec = null)))
    }

    @Test
    fun `fallback after playback error reports HLS and preserves HDR opt in`() {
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
            PlaybackPlanner.plan(probe.copy(videoCodec = "avc1", audioCodec = "aac_latm")).mode
        )
        assertEquals(
            PlaybackMode.Direct,
            PlaybackPlanner.plan(probe.copy(videoCodec = "hvc1", audioCodec = "ac3")).mode
        )
        assertEquals(
            PlaybackMode.Direct,
            PlaybackPlanner.plan(probe.copy(videoCodec = "av01", audioCodec = "opus")).mode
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

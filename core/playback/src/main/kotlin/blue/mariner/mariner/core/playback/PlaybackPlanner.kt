package blue.mariner.mariner.core.playback

import kotlin.math.min

/**
 * Pure direct vs adaptive HLS planner grounded in what Android Media3/ExoPlayer
 * can play, using verified technical facts from the server's technical-info
 * endpoint. Missing, pending, failed or incomplete probes always fall back to
 * adaptive HLS with an explicit [PlaybackReason].
 */
object PlaybackPlanner {
    private val hdrTransfers = setOf("smpte2084", "arib-std-b67", "arib_std_b67")
    private val highBitDepthPixFmtMarkers = listOf(
        "10le",
        "10be",
        "12le",
        "12be",
        "16le",
        "16be",
        "p01",
        "p21"
    )
    private val highBitDepthProfileMarkers = listOf(
        "main 10",
        "high 10",
        "10-bit",
        "10 bit",
        "10bit"
    )

    /**
     * Selects direct play when Media3 and the supplied capabilities can handle
     * the verified container, codecs, and dynamic range; otherwise adaptive
     * HLS. A null probe means no technical info is available.
     */
    fun plan(
        probe: PlaybackProbeSummary?,
        capabilities: PlaybackCapabilities = PlaybackCapabilities()
    ): PlaybackPlan {
        if (probe == null) {
            return hlsPlan(PlaybackReason.ProbeUnavailable, probe, capabilities)
        }
        when (probe.probeState) {
            PlaybackProbeState.Pending ->
                return hlsPlan(PlaybackReason.ProbePending, probe, capabilities)
            PlaybackProbeState.Failed ->
                return hlsPlan(PlaybackReason.ProbeFailed, probe, capabilities)
            PlaybackProbeState.Ok -> Unit
            null -> return hlsPlan(PlaybackReason.ProbeIncomplete, probe, capabilities)
        }

        val containers = parseContainerTokens(probe.container)
        val video = normalizeCodec(probe.videoCodec)
        val audio = normalizeCodec(probe.audioCodec)
        if (containers.isEmpty() || (video == null && audio == null)) {
            return hlsPlan(PlaybackReason.ProbeIncomplete, probe, capabilities)
        }

        if (video == null) {
            if (containers.none {
                    it in normalizedContainers(capabilities.directAudioContainers)
                }
            ) {
                return hlsPlan(PlaybackReason.ContainerUnsupported, probe, capabilities)
            }
            if (audio == null ||
                !normalizedCodecs(capabilities.directAudioCodecs).contains(audio)
            ) {
                return hlsPlan(PlaybackReason.AudioCodecUnsupported, probe, capabilities)
            }
            return PlaybackPlan(mode = PlaybackMode.Direct, reason = PlaybackReason.DirectSupported)
        }

        if (containers.none { it in normalizedContainers(capabilities.directContainers) }) {
            return hlsPlan(PlaybackReason.ContainerUnsupported, probe, capabilities)
        }
        if (!normalizedCodecs(capabilities.directVideoCodecs).contains(video)) {
            return hlsPlan(PlaybackReason.VideoCodecUnsupported, probe, capabilities)
        }
        if (audio != null && !normalizedCodecs(capabilities.directAudioCodecs).contains(audio)) {
            return hlsPlan(PlaybackReason.AudioCodecUnsupported, probe, capabilities)
        }

        val sourceHdr = isHdr(probe)
        val highBitDepth = isHighBitDepth(probe, sourceHdr)
        if (sourceHdr) {
            if (!normalizedCodecs(capabilities.hdrVideoCodecs).contains(video)) {
                return hlsPlan(PlaybackReason.HdrUnsupported, probe, capabilities)
            }
        } else if (highBitDepth) {
            if (!normalizedCodecs(capabilities.highBitDepthVideoCodecs).contains(video)) {
                return hlsPlan(PlaybackReason.HighBitDepth, probe, capabilities)
            }
        }

        return PlaybackPlan(mode = PlaybackMode.Direct, reason = PlaybackReason.DirectSupported)
    }

    /**
     * The mode detail screens may present as an inspected source prediction.
     * Probe-level fallbacks and incomplete summaries return `null` so the safe
     * HLS fallback is never shown as a probe result.
     */
    fun expectedMode(
        probe: PlaybackProbeSummary?,
        capabilities: PlaybackCapabilities = PlaybackCapabilities()
    ): PlaybackMode? {
        if (probe == null || probe.probeState != PlaybackProbeState.Ok) return null
        val result = plan(probe, capabilities)
        return if (result.reason == PlaybackReason.ProbeIncomplete) null else result.mode
    }

    /**
     * Explicit plan for falling back after a direct-play runtime failure. The
     * caller starts a fresh HLS session at the current playhead; HDR opt-in is
     * still limited by the server and device capabilities.
     */
    fun fallbackAfterPlaybackError(
        probe: PlaybackProbeSummary?,
        capabilities: PlaybackCapabilities = PlaybackCapabilities()
    ): PlaybackPlan = hlsPlan(PlaybackReason.PlaybackError, probe, capabilities)

    /**
     * Saved resume position worth resuming. Completed states, non-positive or
     * non-finite positions start from zero; a known duration clamps the result.
     */
    fun resumePosition(
        positionSeconds: Double,
        completed: Boolean,
        knownDurationSeconds: Double? = null
    ): Double {
        if (completed || !positionSeconds.isFinite() || positionSeconds <= 0.0) return 0.0
        val knownDuration = knownDurationSeconds
            ?.takeIf { it.isFinite() && it > 0.0 }
        return if (knownDuration != null) min(positionSeconds, knownDuration) else positionSeconds
    }

    private fun hlsPlan(
        reason: PlaybackReason,
        probe: PlaybackProbeSummary?,
        capabilities: PlaybackCapabilities
    ): PlaybackPlan = PlaybackPlan(
        mode = PlaybackMode.Hls,
        reason = reason,
        requestHdr = probe != null && hdrOptIn(probe, capabilities),
        audioIndex = probe?.hlsAudioIndex
    )

    private fun hdrOptIn(probe: PlaybackProbeSummary, capabilities: PlaybackCapabilities): Boolean {
        if (normalizeCodec(probe.videoCodec) == null) return false
        val sourceHdr = isHdr(probe)
        val highBitDepth = isHighBitDepth(probe, sourceHdr)
        if (!sourceHdr && !highBitDepth) return false
        if (!probe.hdrOutputAvailable) return false
        val outputCodec = normalizeCodec(probe.hdrOutputCodec) ?: return false
        return normalizedCodecs(capabilities.hdrVideoCodecs).contains(outputCodec)
    }

    private fun isHdr(probe: PlaybackProbeSummary): Boolean {
        if (probe.sourceHdr) return true
        val transfer = probe.colorTransfer?.trim()?.lowercase()
        return transfer != null && transfer in hdrTransfers
    }

    private fun isHighBitDepth(probe: PlaybackProbeSummary, sourceHdr: Boolean): Boolean {
        if (sourceHdr || probe.highBitDepth) return true
        val pixFmt = probe.videoPixFmt?.trim()?.lowercase()
        if (pixFmt != null && highBitDepthPixFmtMarkers.any { pixFmt.contains(it) }) return true
        val profile = probe.videoProfile?.trim()?.lowercase()
        return profile != null && highBitDepthProfileMarkers.any { profile.contains(it) }
    }

    private fun normalizedContainers(values: Set<String>): Set<String> =
        values.flatMap { parseContainerTokens(it) }.toSet()

    private fun parseContainerTokens(value: String?): Set<String> = value.orEmpty()
        .split(',')
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    private fun normalizedCodecs(values: Set<String>): Set<String> =
        values.mapNotNull(::normalizeCodec).toSet()

    private fun normalizeCodec(value: String?): String? {
        val raw = value?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when (raw) {
            "avc", "avc1", "h264", "x264" -> "h264"
            "h265", "hev1", "hvc1" -> "hevc"
            "vp08" -> "vp8"
            "av01" -> "av1"
            "aac_latm" -> "aac"
            else -> raw
        }
    }
}

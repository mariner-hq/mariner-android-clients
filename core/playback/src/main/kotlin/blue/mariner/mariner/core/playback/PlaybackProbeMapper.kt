package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.AudioTrackResponse
import blue.mariner.mariner.core.api.TechnicalInfoResponse

/** Freeze the first completed audio decision for each technical summary within a launch. */
class PlaybackAudioSelection {
    private var summaryUpdatedAt: Long? = null
    private var index: Long? = null
    private var tracks = emptyList<AudioTrackResponse>()
    private var options = emptyList<NativeOption>()
    private var overridePlan: PlaybackPlan? = null
    val manualPlan: PlaybackPlan?
        get() = overridePlan?.takeIf { tracks.isNotEmpty() }

    fun reset() {
        summaryUpdatedAt = null
        index = null
        tracks = emptyList()
        options = emptyList()
        overridePlan = null
    }

    fun probe(info: TechnicalInfoResponse): PlaybackProbeSummary {
        options = emptyList()
        val revision = info.summary?.updatedAt
        val state = PlaybackProbeState.fromWire(info.probeState)
        if (revision == null || state != PlaybackProbeState.Ok) {
            // A retry can recover the same source. Keep its choice dormant until verified.
            tracks = emptyList()
            return info.toPlaybackProbeSummary(index = null)
        }
        tracks = info.selectableAudio()
        if (summaryUpdatedAt != revision) {
            summaryUpdatedAt = revision
            overridePlan = null
            index = info.preferredAudioIndex
        }
        val probe = info.toPlaybackProbeSummary(index, overridePlan != null)
        index = probe.hlsAudioIndex
        if (index == null) overridePlan = null
        return probe
    }

    fun invalidateOptions() {
        options = emptyList()
    }

    fun choices(): List<NativeOption> {
        if (options.isEmpty()) {
            options = tracks.mapIndexed { ordinal, track ->
                NativeOption(
                    NativeSetting.Audio,
                    track.trackIndex == (index ?: tracks.first().trackIndex),
                    ordinal + 1,
                    track.language?.trim(),
                    track.title?.trim(),
                    track.channels?.toSafeInt() ?: 0,
                    serverAudioIndex = track.trackIndex,
                    commentary = track.commentary,
                    audioDescription = track.visualImpaired
                )
            }
        }
        return options
    }

    fun switch(
        option: NativeOption,
        plan: PlaybackPlan,
        probe: PlaybackProbeSummary
    ): PlaybackProbeSummary? {
        if (plan.mode != PlaybackMode.Hls || option.selected || option !in options) return null
        val track = tracks.singleOrNull { it.trackIndex == option.serverAudioIndex } ?: return null
        index = track.trackIndex
        options = emptyList()
        overridePlan = plan.copy(audioIndex = index)
        return probe.copy(
            hlsAudioIndex = index,
            audioCodec = track.codec,
            audioLanguage = track.language?.trim()?.lowercase()?.ifBlank { null }
        )
    }
}

private fun TechnicalInfoResponse.selectableAudio(): List<AudioTrackResponse> =
    audioTracks.takeIf { tracks ->
        hlsAudioSelection &&
            !summary?.videoCodec.isNullOrBlank() &&
            tracks.size > 1 &&
            tracks.all { it.trackIndex >= 0 } &&
            tracks.distinctBy { it.trackIndex }.size == tracks.size
    }.orEmpty()

/** Maps the verified technical-info DTO into the core playback probe summary. */
fun TechnicalInfoResponse.toPlaybackProbeSummary(
    index: Long? = preferredAudioIndex,
    manual: Boolean = false
): PlaybackProbeSummary {
    val detail = summary
    val selected = selectableAudio().singleOrNull { it.trackIndex == index }
        ?.takeUnless { !manual && (it.commentary || it.visualImpaired) }
    return PlaybackProbeSummary(
        probeState = PlaybackProbeState.fromWire(probeState),
        container = detail?.container,
        videoCodec = detail?.videoCodec,
        audioCodec = selected?.codec ?: detail?.audioCodec,
        videoPixFmt = detail?.videoPixFmt,
        videoProfile = detail?.videoProfile,
        colorTransfer = detail?.colorTransfer,
        resolutionWidth = detail?.resolutionWidth?.toSafeInt(),
        resolutionHeight = detail?.resolutionHeight?.toSafeInt(),
        durationSeconds = detail?.durationSeconds,
        sourceHdr = sourceHdr,
        highBitDepth = highBitDepth,
        hdrOutputAvailable = hdrOutputAvailable,
        hdrOutputCodec = hdrOutputCodec,
        hlsAudioIndex = selected?.trackIndex,
        audioLanguage = (selected ?: audioTracks.firstOrNull())
            ?.language
            ?.trim()
            ?.lowercase(java.util.Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
    )
}

private fun Long.toSafeInt(): Int? =
    if (this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) toInt() else null

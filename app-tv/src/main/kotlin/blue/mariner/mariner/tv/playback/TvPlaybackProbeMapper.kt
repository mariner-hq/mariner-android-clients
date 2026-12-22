package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.playback.PlaybackProbeState
import blue.mariner.mariner.core.playback.PlaybackProbeSummary
import java.util.Locale

/** Maps verified technical-info DTOs into core playback probe summaries. */
internal fun TechnicalInfoResponse.toTvPlaybackProbeSummary(): PlaybackProbeSummary {
    val detail = summary
    return PlaybackProbeSummary(
        probeState = PlaybackProbeState.fromWire(probeState),
        container = detail?.container,
        videoCodec = detail?.videoCodec,
        audioCodec = detail?.audioCodec,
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
        audioLanguage = audioTracks.firstOrNull()
            ?.language
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
    )
}

private fun Long.toSafeInt(): Int? =
    if (this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) toInt() else null

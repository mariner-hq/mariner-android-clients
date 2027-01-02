package blue.mariner.mariner.core.playback

/**
 * Why the planner selected a delivery mode.
 *
 * Every reason other than [DirectSupported] selects [PlaybackMode.Hls]. The
 * probe-level reasons are safe fallbacks when technical facts are unavailable
 * or incomplete; they are never a prediction of the played source for detail
 * screens (see [PlaybackPlanner.expectedMode]).
 */
enum class PlaybackReason {
    DirectSupported,
    ProbeUnavailable,
    ProbePending,
    ProbeFailed,
    ProbeIncomplete,
    ContainerUnsupported,
    VideoCodecUnsupported,
    AudioCodecUnsupported,
    HighBitDepth,
    HdrUnsupported,
    PlaybackError
}

/**
 * Result of planning one playback request.
 *
 * [requestHdr] is true only when the selected mode is HLS, the source is HDR or
 * high bit depth, the server reports an HDR output path, and the device can
 * decode and present the server's advertised HDR output codec. Pass it as the
 * `hdr` query parameter when starting the HLS session; false asks for the
 * server's SDR tone-mapped default.
 */
data class PlaybackPlan(
    val mode: PlaybackMode,
    val reason: PlaybackReason,
    val requestHdr: Boolean = false,
    val audioIndex: Long? = null
)

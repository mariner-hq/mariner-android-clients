package blue.mariner.mariner.core.playback

/**
 * Probe verdict from `GET /api/v1/items/{id}/technical-info`.
 *
 * Maps from the server `probe_state` values: `pending`, `ok` and `failed`.
 * A `null` state on [PlaybackProbeSummary] represents an unrecognized or
 * missing verdict and is treated as an incomplete probe.
 */
enum class PlaybackProbeState {
    Pending,
    Ok,
    Failed;

    companion object {
        /** Maps the wire value additively; unknown values return `null`. */
        fun fromWire(value: String?): PlaybackProbeState? = when (value?.trim()?.lowercase()) {
            "pending" -> Pending
            "ok" -> Ok
            "failed" -> Failed
            else -> null
        }
    }
}

/**
 * Verified technical facts used to plan direct vs adaptive HLS playback.
 *
 * This is deliberately independent of `core:api` DTOs so playback rules do not
 * race API contract changes. Map `TechnicalInfoResponse` into this model:
 *
 * - `probe_state` -> [probeState] (use [PlaybackProbeState.fromWire]).
 * - `summary.container` -> [container].
 * - `summary.video_codec` -> [videoCodec].
 * - `summary.audio_codec` -> [audioCodec].
 * - `summary.video_pix_fmt` -> [videoPixFmt].
 * - `summary.video_profile` -> [videoProfile].
 * - `summary.color_transfer` -> [colorTransfer].
 * - `summary.resolution_width` -> [resolutionWidth].
 * - `summary.resolution_height` -> [resolutionHeight].
 * - `summary.duration_seconds` -> [durationSeconds].
 * - `source_hdr` -> [sourceHdr].
 * - `high_bit_depth` -> [highBitDepth].
 * - `hdr_output_available` -> [hdrOutputAvailable].
 * - `hdr_output_codec` -> [hdrOutputCodec].
 * - Selected audio track language -> [audioLanguage] (trimmed and
 *   lowercased), used by `foreign_audio` subtitle selection.
 *
 * `summary` is null for pending or failed probes; leave the summary fields null
 * in that case. The server's boolean HDR flags default safely to `false` when
 * omitted by an older server; the planner also derives HDR and high bit depth
 * from `video_pix_fmt`, `video_profile` and `color_transfer` when present.
 */
data class PlaybackProbeSummary(
    val probeState: PlaybackProbeState? = null,
    val container: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val videoPixFmt: String? = null,
    val videoProfile: String? = null,
    val colorTransfer: String? = null,
    val resolutionWidth: Int? = null,
    val resolutionHeight: Int? = null,
    val durationSeconds: Double? = null,
    val sourceHdr: Boolean = false,
    val highBitDepth: Boolean = false,
    val hdrOutputAvailable: Boolean = false,
    val hdrOutputCodec: String? = null,
    val audioLanguage: String? = null,
    val hlsAudioIndex: Long? = null
)

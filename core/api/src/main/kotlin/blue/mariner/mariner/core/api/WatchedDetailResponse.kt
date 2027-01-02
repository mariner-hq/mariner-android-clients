package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Viewer state without launching playback. Missing and non-video items have no snapshot. */
@Serializable
data class WatchedDetailResponse(val eligible: Boolean, val snapshot: PlaybackSyncResponse?)

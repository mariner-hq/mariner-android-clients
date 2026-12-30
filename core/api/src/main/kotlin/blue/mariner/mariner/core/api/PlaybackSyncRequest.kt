package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Immutable online sample. The server compares the entire payload on retry. */
@Serializable
data class PlaybackSyncRequest(
    val intent: String,
    @SerialName("mutation_id") val mutationId: String,
    @SerialName("base_revision") val baseRevision: Long?,
    @SerialName("expected_viewer") val expectedViewer: String?,
    @SerialName("launch_id") val launchId: String?,
    @SerialName("position_seconds") val positionSeconds: Double?,
    @SerialName("duration_seconds") val durationSeconds: Double?
) {
    init {
        require(intent == "progress" || intent == "replay")
        require(baseRevision != null && baseRevision >= 0)
        require(!expectedViewer.isNullOrBlank())
        require(positionSeconds != null && positionSeconds in 0.0..31_536_000.0)
        require(durationSeconds != null && durationSeconds > 0 && durationSeconds <= 31_536_000)
    }
}

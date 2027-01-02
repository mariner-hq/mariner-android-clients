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
        require(baseRevision != null && baseRevision >= 0)
        require(!expectedViewer.isNullOrBlank())
        require(mutationId.isNotBlank())
        when (intent) {
            "progress", "replay" -> {
                require(positionSeconds != null && positionSeconds in 0.0..31_536_000.0)
                require(
                    durationSeconds != null && durationSeconds > 0 && durationSeconds <= 31_536_000
                )
            }
            "watched", "reset" ->
                require(launchId == null && positionSeconds == null && durationSeconds == null)
            else -> throw IllegalArgumentException("Invalid playback intent")
        }
    }

    companion object {
        fun watched(mutationId: String, baseRevision: Long, expectedViewer: String) =
            PlaybackSyncRequest(
                "watched",
                mutationId,
                baseRevision,
                expectedViewer,
                null,
                null,
                null
            )

        fun reset(mutationId: String, baseRevision: Long, expectedViewer: String) =
            PlaybackSyncRequest("reset", mutationId, baseRevision, expectedViewer, null, null, null)
    }
}

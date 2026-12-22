package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /api/v1/parties/{id}/control`.
 *
 * Server-verified `action` values:
 * - `play` and `pause` carry only `action`
 * - `seek` requires `position` (seconds)
 * - `set_subtitle` carries `track_id` (null or omitted clears the burn-in)
 */
@Serializable
data class ControlAction(
    @SerialName("action")
    val action: String,
    @SerialName("position")
    val position: Double? = null,
    @SerialName("track_id")
    val trackId: String? = null
) {
    companion object {
        fun play(): ControlAction = ControlAction(action = "play")

        fun pause(): ControlAction = ControlAction(action = "pause")

        fun seek(position: Double): ControlAction =
            ControlAction(action = "seek", position = position)

        fun setSubtitle(trackId: String?): ControlAction =
            ControlAction(action = "set_subtitle", trackId = trackId)
    }
}

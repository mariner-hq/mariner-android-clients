package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `POST /api/v1/parties/{id}/ready`. */
@Serializable
data class ReadyRequest(
    @SerialName("ready")
    val ready: Boolean
)

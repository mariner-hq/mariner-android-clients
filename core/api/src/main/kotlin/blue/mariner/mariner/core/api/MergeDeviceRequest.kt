package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `POST /api/v1/me/devices/{id}/merge`. */
@Serializable
data class MergeDeviceRequest(
    @SerialName("target_id")
    val targetId: String
)

package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `PATCH /api/v1/me/devices/{id}`; null clears the name. */
@Serializable
data class RenameDeviceRequest(
    @SerialName("name")
    val name: String? = null
)

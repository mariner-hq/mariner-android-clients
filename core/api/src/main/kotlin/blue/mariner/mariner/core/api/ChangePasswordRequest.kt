package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `PUT /api/v1/me/password`; never logged or persisted. */
@Serializable
data class ChangePasswordRequest(
    @SerialName("current_password")
    val currentPassword: String,
    @SerialName("new_password")
    val newPassword: String
) {
    override fun toString(): String =
        "ChangePasswordRequest(currentPassword=<redacted>, newPassword=<redacted>)"
}

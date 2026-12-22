package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Result of a successful self-service password change (always `password_changed`). */
@Serializable
data class ChangePasswordResponse(val status: String)

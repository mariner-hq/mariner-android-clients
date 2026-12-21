package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Response body of `POST /api/v1/auth/login`. */
@Serializable
data class AuthResponse(val token: String, val user: User) {
    override fun toString(): String = "AuthResponse(token=<redacted>, user=$user)"
}

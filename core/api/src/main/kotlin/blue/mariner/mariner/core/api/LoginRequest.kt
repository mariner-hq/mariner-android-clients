package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Request body for `POST /api/v1/auth/login`. */
@Serializable
data class LoginRequest(val username: String, val password: String) {
    override fun toString(): String = "LoginRequest(username=$username, password=<redacted>)"
}

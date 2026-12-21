package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.LoginResult
import blue.mariner.mariner.core.api.User
import kotlinx.serialization.Serializable

/** Local session state for one signed-in Mariner account. */
@Serializable
data class Session(
    val serverUrl: String,
    val sessionToken: String,
    val deviceToken: String? = null,
    val userId: String = "",
    val username: String,
    val displayName: String? = null,
    val isAdmin: Boolean = false,
    val profileKind: String = ""
) {
    /** Display name for Home, falling back to the username when unset. */
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf(String::isNotEmpty) ?: username

    override fun toString(): String = "Session(" +
        "serverUrl=$serverUrl, sessionToken=<redacted>, " +
        "deviceToken=${if (deviceToken == null) "null" else "<redacted>"}, " +
        "userId=$userId, username=$username, displayName=$displayName, " +
        "isAdmin=$isAdmin, profileKind=$profileKind)"

    companion object {
        fun fromLogin(serverAddress: String, result: LoginResult): Session {
            val user = result.auth.user
            return Session(
                serverUrl = serverAddress,
                sessionToken = result.auth.token,
                deviceToken = result.deviceToken,
                userId = user.id,
                username = user.username,
                displayName = user.resolvedDisplayName(),
                isAdmin = user.isAdmin,
                profileKind = user.profile.kind
            )
        }
    }
}

internal fun Session.updatedWith(user: User): Session = copy(
    userId = user.id,
    username = user.username,
    displayName = user.resolvedDisplayName(),
    isAdmin = user.isAdmin,
    profileKind = user.profile.kind
)

private fun User.resolvedDisplayName(): String? {
    val userDisplayName = displayName?.trim()?.takeIf(String::isNotEmpty)
    return userDisplayName ?: profile.displayName.trim().takeIf(String::isNotEmpty)
}

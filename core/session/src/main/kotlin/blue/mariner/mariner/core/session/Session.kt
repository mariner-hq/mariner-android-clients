package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.LoginResult
import blue.mariner.mariner.core.api.User
import blue.mariner.mariner.core.api.UserProfile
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
    val profileKind: String = "",
    val profileId: String = "",
    val avatarKey: String? = null,
    val maxContentRating: String? = null,
    val themeId: String? = null
) {
    /** Display name for Home, falling back to the username when unset. */
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf(String::isNotEmpty) ?: username

    override fun toString(): String = "Session(" +
        "serverUrl=$serverUrl, sessionToken=<redacted>, " +
        "deviceToken=${if (deviceToken == null) "null" else "<redacted>"}, " +
        "userId=$userId, username=$username, displayName=$displayName, " +
        "isAdmin=$isAdmin, profileKind=$profileKind, profileId=$profileId, " +
        "avatarKey=$avatarKey, maxContentRating=$maxContentRating, themeId=$themeId)"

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
                profileKind = user.profile.kind,
                profileId = user.profile.id,
                avatarKey = user.profile.avatarKey,
                maxContentRating = user.profile.maxContentRating,
                themeId = user.profile.themeId
            )
        }
    }
}

internal fun Session.updatedWith(user: User): Session = copy(
    userId = user.id,
    username = user.username,
    displayName = user.resolvedDisplayName(),
    isAdmin = user.isAdmin,
    profileKind = user.profile.kind,
    profileId = user.profile.id,
    avatarKey = user.profile.avatarKey,
    maxContentRating = user.profile.maxContentRating,
    themeId = user.profile.themeId
)

internal fun Session.updatedWith(profile: UserProfile): Session = copy(
    displayName = profile.displayName.trim().takeIf(String::isNotEmpty)
        ?: displayName?.trim()?.takeIf(String::isNotEmpty)
        ?: username,
    profileKind = profile.kind,
    profileId = profile.id,
    avatarKey = profile.avatarKey,
    maxContentRating = profile.maxContentRating,
    themeId = profile.themeId
)

private fun User.resolvedDisplayName(): String? {
    val profileDisplayName = profile.displayName.trim().takeIf(String::isNotEmpty)
    val userDisplayName = displayName?.trim()?.takeIf(String::isNotEmpty)
    return profileDisplayName ?: userDisplayName
}

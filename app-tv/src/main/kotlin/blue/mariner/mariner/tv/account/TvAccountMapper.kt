package blue.mariner.mariner.tv.account

import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.tv.TvSignedInProfile
import javax.inject.Inject

/** Maps session and profile data into the immutable TV account header model. */
class TvAccountMapper @Inject constructor() {
    fun mapProfile(session: Session): TvSignedInProfile = TvSignedInProfile(
        displayName = session.effectiveDisplayName,
        username = session.username,
        serverUrl = session.serverUrl,
        isAdmin = session.isAdmin,
        personaKind = session.profileKind,
        maxContentRating = session.maxContentRating,
        avatarKey = session.avatarKey
    )

    fun applyProfile(existing: TvSignedInProfile, profile: UserProfile): TvSignedInProfile {
        val displayName = profile.displayName.trim().takeIf(String::isNotEmpty)
            ?: existing.displayName.trim().takeIf(String::isNotEmpty)
            ?: existing.username
        return existing.copy(
            displayName = displayName,
            personaKind = profile.kind,
            maxContentRating = profile.maxContentRating,
            avatarKey = profile.avatarKey
        )
    }
}

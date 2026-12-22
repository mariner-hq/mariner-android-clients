package blue.mariner.mariner.core.session

/** Captures the server, account and profile a profile update belongs to. */
data class SessionProfileFence(val serverUrl: String, val userId: String, val profileId: String) {
    companion object {
        fun from(session: Session): SessionProfileFence = SessionProfileFence(
            serverUrl = session.serverUrl,
            userId = session.userId,
            profileId = session.profileId
        )
    }
}

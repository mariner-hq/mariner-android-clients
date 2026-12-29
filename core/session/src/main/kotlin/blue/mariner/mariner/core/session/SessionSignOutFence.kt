package blue.mariner.mariner.core.session

/**
 * Nonsecret fence identifying one active session generation. It carries no
 * credential material and is safe to pass through UI state and operations.
 */
data class SessionSignOutFence(val serverUrl: String, val userId: String, val generation: Long) {
    companion object {
        fun from(session: Session, generation: Long): SessionSignOutFence =
            SessionSignOutFence(session.serverUrl, session.userId, generation)
    }
}

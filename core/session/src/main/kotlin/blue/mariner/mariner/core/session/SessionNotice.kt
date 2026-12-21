package blue.mariner.mariner.core.session

/** Typed session lifecycle notices for the UI. */
sealed interface SessionNotice {
    /** The server rejected the stored session and local credentials were cleared. */
    data object SessionExpired : SessionNotice

    /** Session storage failed and local account state was cleared. */
    data object PersistenceFailed : SessionNotice
}

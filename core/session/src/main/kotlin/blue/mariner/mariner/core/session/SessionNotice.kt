package blue.mariner.mariner.core.session

/** Typed session lifecycle notices for the UI. */
sealed interface SessionNotice {
    /** The server rejected the stored session and local credentials were cleared. */
    data object SessionExpired : SessionNotice

    /** Sign-in succeeded but the session could not be persisted. */
    data object SessionNotSaved : SessionNotice

    /** A stored session could not be read or restored; the viewer stays signed out. */
    data object SessionRestoreFailed : SessionNotice

    /** Sign-out cleared in-memory state but persistence could not be cleared. */
    data object SignOutClearFailed : SessionNotice
}

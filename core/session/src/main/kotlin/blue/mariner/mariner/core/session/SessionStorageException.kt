package blue.mariner.mariner.core.session

/** Raised when encrypted session storage cannot be read or written. */
class SessionStorageException(cause: Throwable) : Exception("Session storage failure", cause)

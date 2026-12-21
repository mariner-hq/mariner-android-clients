package blue.mariner.mariner.core.session

/** Persistent storage for the active session. Implementations encrypt at rest. */
interface SessionPersistence {
    suspend fun read(): Session?

    suspend fun write(session: Session)

    suspend fun clear()
}

/** In-memory persistence used by tests and previews. */
class InMemorySessionPersistence(initial: Session? = null) : SessionPersistence {
    private var session: Session? = initial

    override suspend fun read(): Session? = session

    override suspend fun write(session: Session) {
        this.session = session
    }

    override suspend fun clear() {
        session = null
    }
}

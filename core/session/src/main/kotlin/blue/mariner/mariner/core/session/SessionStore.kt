package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Owns the active session and supplies credentials to the API boundary. */
class SessionStore(private val persistence: SessionPersistence) : AuthCredentialsProvider {
    private val state = MutableStateFlow<Session?>(null)

    val session: StateFlow<Session?> = state.asStateFlow()

    suspend fun restore() {
        state.value = persistence.read()
    }

    suspend fun save(session: Session) {
        persistence.write(session)
        state.value = session
    }

    suspend fun clear() {
        persistence.clear()
        state.value = null
    }

    override fun current(): AuthCredentials? {
        val session = state.value ?: return null
        return AuthCredentials(session.sessionToken, session.deviceToken)
    }
}

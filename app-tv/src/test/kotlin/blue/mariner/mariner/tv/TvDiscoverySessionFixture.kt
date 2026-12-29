package blue.mariner.mariner.tv

import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient

/** Reauthentication replaces the client even when every account field stays the same. */
internal fun FakeTvSessionGateway.replaceSignIn() {
    val current = checkNotNull(session.value)
    client = MarinerApiClient(current.serverUrl, AuthCredentialsProvider { null })
    sessionState.value = current.copy(sessionToken = "replacement")
}

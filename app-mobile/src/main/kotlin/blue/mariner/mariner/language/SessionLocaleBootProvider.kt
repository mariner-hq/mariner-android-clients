package blue.mariner.mariner.language

import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.LocaleBootResponse
import blue.mariner.mariner.core.session.MarinerApiClientFactory
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.session.SessionGateway

/** Supplies the verified server locale boot payload, or null when no server is known. */
fun interface LocaleBootProvider {
    suspend fun fetch(): LocaleBootResponse?
}

/**
 * Loads `/api/v1/locale/boot.js` from the active authenticated client, or
 * anonymously from the remembered server address before sign-in. Errors
 * propagate so the locale controller can fall back to the device locale.
 */
class SessionLocaleBootProvider(
    private val sessionGateway: SessionGateway,
    private val serverAddressPreferences: ServerAddressPreferences,
    private val clientFactory: MarinerApiClientFactory = MarinerApiClientFactory.Default
) : LocaleBootProvider {
    override suspend fun fetch(): LocaleBootResponse? {
        val session = sessionGateway.session.value
        val client = sessionGateway.authenticatedClient()
            ?: session?.serverUrl?.let { serverUrl ->
                clientFactory.create(serverUrl, AuthCredentialsProvider { null })
            }
            ?: serverAddressPreferences.restore()?.let { serverUrl ->
                clientFactory.create(serverUrl, AuthCredentialsProvider { null })
            }
            ?: return null
        return client.localeBoot()
    }
}

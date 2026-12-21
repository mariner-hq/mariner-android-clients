package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient

/** Creates API clients scoped to one server address and credential provider. */
fun interface MarinerApiClientFactory {
    fun create(serverUrl: String, credentials: AuthCredentialsProvider): MarinerApiClient

    companion object {
        /** Production factory backed by the real Retrofit/OkHttp boundary. */
        val Default: MarinerApiClientFactory = MarinerApiClientFactory { serverUrl, credentials ->
            MarinerApiClient(serverUrl, credentials)
        }
    }
}

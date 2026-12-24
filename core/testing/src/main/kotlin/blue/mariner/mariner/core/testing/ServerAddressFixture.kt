package blue.mariner.mariner.core.testing

import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import kotlinx.coroutines.CompletableDeferred

class RecordingServerAddressPreferences : ServerAddressPreferences {
    private val delegate = InMemoryServerAddressPreferences()
    val remembered = mutableListOf<String>()

    override suspend fun restore(): String? = delegate.restore()

    override suspend fun remember(serverAddress: String): String? {
        remembered += serverAddress
        return delegate.remember(serverAddress)
    }

    override suspend fun clear() {
        delegate.clear()
    }
}

class DeferredServerAddressPreferences : ServerAddressPreferences {
    val result = CompletableDeferred<String?>()

    override suspend fun restore(): String? = result.await()

    override suspend fun remember(serverAddress: String): String? = null

    override suspend fun clear() {}
}

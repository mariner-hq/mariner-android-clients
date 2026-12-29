package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.session.SessionGateway
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Offline keys survive sign-in. Network operations belong to one login only. */
internal fun SessionGateway.downloadFence(key: OfflineAccountKey): SessionSignOutFence? =
    currentSignOutFence()?.takeIf {
        it.userId.isNotBlank() &&
            it.userId == key.accountId &&
            OfflineAccountIdentity.serverKey(it.serverUrl) == key.serverKey
    }

/** Carries the initiating login through the core repository's IO dispatch and mutation lock. */
internal class DownloadCleanupOwner(val fence: SessionSignOutFence) :
    AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<DownloadCleanupOwner>
}

internal val OfflineDownloadFailure?.isUnauthorized: Boolean
    get() = this is OfflineDownloadFailure.Api && error is MarinerError.Unauthorized

internal fun SessionGateway.downloadClient(fence: SessionSignOutFence): MarinerApiClient? =
    authenticatedClient()?.takeIf { currentSignOutFence() == fence }

internal suspend fun SessionGateway.downloadFailure(
    fence: SessionSignOutFence,
    error: MarinerError
): OfflineDownloadFailure.Api {
    if (error is MarinerError.Unauthorized) expireDownloadSession(fence)
    return OfflineDownloadFailure.Api(error)
}

internal suspend fun SessionGateway.expireDownloadSession(fence: SessionSignOutFence) {
    if (currentSignOutFence() != fence) return
    try {
        handleUnauthorized(fence)
    } catch (_: SessionStorageException) {
        // The store has already cleared the active session and published its notice.
    }
}

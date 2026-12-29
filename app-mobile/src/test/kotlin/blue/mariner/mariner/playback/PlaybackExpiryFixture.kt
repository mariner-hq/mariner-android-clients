package blue.mariner.mariner.playback

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Hold expiry between dispatch and the store's generation check, even across a UI reset. */
internal class PlaybackExpiryFixture(
    val owner: DiscoveryBreadthSessionFixture = DiscoveryBreadthSessionFixture()
) : SessionGateway by owner {
    val dispatched = CompletableDeferred<SessionSignOutFence>()
    val release = CompletableDeferred<Unit>()
    val expired = CompletableDeferred<Boolean>()

    override suspend fun handleUnauthorized() = error("Missing playback sign-in generation")

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean =
        withContext(NonCancellable) {
            dispatched.complete(fence)
            release.await()
            owner.handleUnauthorized(fence).also { expired.complete(it) }
        }
}

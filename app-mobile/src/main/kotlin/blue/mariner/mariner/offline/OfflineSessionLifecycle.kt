package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.session.SessionGateway

/**
 * Coordinates offline catalogue restore, remote reconciliation, pending work
 * and sign-out purge around the session lifecycle. Sign-out and expiry purges
 * are local-only and never call the remote download cleaner.
 */
class OfflineSessionLifecycle(
    private val sessionGateway: SessionGateway,
    private val downloadsGateway: OfflineDownloadsGateway,
    private val coordinator: OfflineDownloadCoordinator,
    private val queue: DownloadWorkQueue,
    private val repository: OfflineDownloadRepository
) : OfflineSessionHooks {
    @Volatile
    private var lastAccount: OfflineAccountKey? = null

    override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
        if (session == null) {
            val previous = lastAccount
            lastAccount = null
            if (previous != null) {
                queue.cancelAccount(previous.serverKey, previous.accountId)
                coordinator.signOutPurge(previous.serverKey, previous.accountId)
            }
            return OfflineSessionActivationOutcome(
                restore = null,
                retry = repository.retryPendingDeletions(cleaner = null),
                sync = null
            )
        }
        return activate(session)
    }

    override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome =
        activate(session)

    override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome =
        activate(session)

    override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome {
        val key = session?.let(OfflineAccountIdentity::from) ?: lastAccount
        if (key == null) return OfflineSessionSignOutOutcome(purge = null)
        val purge = coordinator.signOutPurge(key.serverKey, key.accountId)
        if (lastAccount == key) lastAccount = null
        return OfflineSessionSignOutOutcome(purge = purge)
    }

    /**
     * Reconciles account-scoped local rows on foreground (cleaning expired or
     * missing copies) and retries pending local and explicit remote deletions.
     */
    override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary {
        if (session == null) {
            return repository.retryPendingDeletions(cleaner = null)
        }
        val key = OfflineAccountIdentity.from(session) ?: return OfflineRetrySummary(0, 0)
        val fence = sessionGateway.downloadFence(key) ?: return OfflineRetrySummary(0, 0)
        downloadsGateway.restoreLocalCatalogue(session)
        if (sessionGateway.currentSignOutFence() != fence) return OfflineRetrySummary(0, 0)
        return downloadsGateway.retryPendingDeletions(session)
    }

    private suspend fun activate(session: Session): OfflineSessionActivationOutcome {
        val key = OfflineAccountIdentity.from(session)
            ?: return OfflineSessionActivationOutcome(
                restore = null,
                retry = OfflineRetrySummary(0, 0),
                sync = OfflineSyncOutcome.Failure(
                    OfflineDownloadFailure.Local(
                        OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE
                    )
                )
            )
        val previous = lastAccount
        if (previous != null && previous != key) {
            queue.cancelAccount(previous.serverKey, previous.accountId)
        }
        lastAccount = key
        val fence = sessionGateway.downloadFence(key)
        if (fence == null) {
            return OfflineSessionActivationOutcome(
                restore = null,
                retry = OfflineRetrySummary(0, 0),
                sync = OfflineSyncOutcome.Failure(
                    OfflineDownloadFailure.Api(MarinerError.Unauthorized())
                )
            )
        }
        val restored = downloadsGateway.restoreLocalCatalogue(session)
        if (sessionGateway.currentSignOutFence() != fence) {
            return OfflineSessionActivationOutcome(restored, OfflineRetrySummary(0, 0), null)
        }
        val retry = downloadsGateway.retryPendingDeletions(session)
        val sync = if (restored.pendingPurge || sessionGateway.currentSignOutFence() != fence) {
            null
        } else {
            downloadsGateway.syncServerDownloads(session)
        }
        return OfflineSessionActivationOutcome(
            restore = restored,
            retry = retry,
            sync = sync
        )
    }
}

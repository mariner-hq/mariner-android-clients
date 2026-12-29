package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope

internal class OfflineLifecycleFixture(scope: TestScope, session: Session?) {
    val gateway = OfflineFakeSessionGateway(session)
    val hooks = RecordingOfflineHooks()
    val releases = CopyOnWriteArrayList<String>()
    private val playback = LocalPlaybackAccess()
    val coordinator = SessionLifecycleCoordinator(gateway, hooks, playback)

    init {
        scope.backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            playback.releaseSignals.collect { releases += "release" }
        }
    }

    suspend fun restore() {
        coordinator.onRestoreCompleted()
        hooks.events.clear()
    }
}

internal class RecordingOfflineHooks : OfflineSessionHooks {
    val events = CopyOnWriteArrayList<String>()
    val purgeCalls get() = events.count { it.startsWith("signOut:") }
    val restoreNullCalls get() = events.count { it == "restore:null" }
    var restoreCalls = 0
    var onRestoreHandler: suspend (Session?) -> Unit = {}
    var onSignedInHandler: suspend (Session) -> Unit = {}
    var onSignOutHandler: suspend (Session?) -> Unit = {}
    var onRetryHandler: suspend (Session?) -> Unit = {}
    var onSignOutOutcome: OfflinePurgeOutcome = OfflinePurgeOutcome(complete = true)
    var maintenanceSummary: OfflineRetrySummary = OfflineRetrySummary(0, 0)

    override suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome {
        restoreCalls += 1
        onRestoreHandler(session)
        events += "restore:${session?.userId}"
        return activation()
    }

    override suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome {
        events += "signedIn:${session.userId}"
        onSignedInHandler(session)
        return activation()
    }

    override suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome {
        events += "switched:${session.userId}"
        return activation()
    }

    override suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome {
        onSignOutHandler(session)
        events += "signOut:${session?.userId}"
        return OfflineSessionSignOutOutcome(onSignOutOutcome)
    }

    override suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary {
        onRetryHandler(session)
        events += "maintenance:${session?.userId}"
        return maintenanceSummary
    }

    private fun activation(): OfflineSessionActivationOutcome = OfflineSessionActivationOutcome(
        restore = OfflineRestoreResult(emptyList(), emptyList(), emptyList(), false),
        retry = OfflineRetrySummary(0, 0),
        sync = null
    )
}

package blue.mariner.mariner

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.offline.SessionLifecycleCoordinator
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Owns the signed-in/signed-out shell and exposes typed session notices. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    @ApplicationContext private val context: Context,
    private val lifecycleCoordinator: SessionLifecycleCoordinator
) : ViewModel() {
    private val restored = MutableStateFlow(false)
    private val noticeVisible = MutableStateFlow(true)

    internal val activeServer = sessionGateway.session.map { it?.serverUrl }

    val uiState: StateFlow<AppUiState> = combine(
        sessionGateway.session,
        sessionGateway.notice.onEach { noticeVisible.value = true },
        restored,
        noticeVisible,
        lifecycleCoordinator.maintenanceNotice
    ) { session, notice, restoreFinished, showNotice, maintenanceFailed ->
        when {
            session != null -> AppUiState.SignedIn(
                displayName = session.effectiveDisplayName,
                maintenanceNotice = if (maintenanceFailed) {
                    context.getString(R.string.common_maintenanceFailed)
                } else {
                    null
                },
                noticeMessage = if (showNotice) notice?.let(::signedInNoticeMessage) else null
            )
            !restoreFinished -> AppUiState.Restoring
            else -> AppUiState.SignedOut(
                noticeMessage = if (showNotice) notice?.let(::noticeMessage) else null,
                maintenanceNotice = if (maintenanceFailed) {
                    context.getString(R.string.common_maintenancePendingSignedOut)
                } else {
                    null
                }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState.Restoring)

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                lifecycleCoordinator.onSessionChanged(session)
            }
        }
        viewModelScope.launch {
            try {
                sessionGateway.restore()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway exposes typed notices through its notice flow.
            } finally {
                lifecycleCoordinator.onRestoreCompleted()
                restored.value = true
            }
        }
    }

    /** Preserves the existing parameterless call by binding to the current session fence. */
    fun signOut() {
        val fence = sessionGateway.currentSignOutFence() ?: return
        signOut(fence)
    }

    /**
     * Submits sign-out for the confirmed [fence]. Returns false for a stale or
     * already-cleared fence so the UI can allow a retry; duplicate protection is
     * provided by the atomic store acceptance for each session generation.
     */
    fun signOut(fence: SessionSignOutFence): Boolean {
        if (sessionGateway.currentSignOutFence() != fence) return false
        viewModelScope.launch {
            try {
                lifecycleCoordinator.signOut(fence)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // Local state is already cleared; SignOutClearFailed is surfaced as a notice.
            }
        }
        return true
    }

    fun onForeground() {
        viewModelScope.launch {
            lifecycleCoordinator.onForeground()
        }
    }

    fun clearNotice() {
        noticeVisible.value = false
        sessionGateway.clearNotice()
    }

    fun clearMaintenanceNotice() {
        lifecycleCoordinator.clearMaintenanceNotice()
    }

    fun retryMaintenance() {
        viewModelScope.launch {
            lifecycleCoordinator.onForeground()
        }
    }

    private fun noticeMessage(notice: SessionNotice): String = when (notice) {
        SessionNotice.SessionExpired -> context.getString(R.string.login_sessionExpired)
        SessionNotice.SessionNotSaved -> context.getString(R.string.login_sessionNotSaved)
        SessionNotice.SessionRestoreFailed -> context.getString(R.string.login_sessionRestoreFailed)
        SessionNotice.SignOutClearFailed -> context.getString(R.string.login_signOutClearFailed)
    }

    private fun signedInNoticeMessage(notice: SessionNotice): String = when (notice) {
        SessionNotice.SessionNotSaved -> context.getString(R.string.account_storageNotSaved)
        SessionNotice.SessionRestoreFailed -> context.getString(
            R.string.account_storageRefreshFailed
        )
        SessionNotice.SessionExpired -> context.getString(R.string.login_sessionExpired)
        SessionNotice.SignOutClearFailed -> context.getString(R.string.login_signOutClearFailed)
    }
}
